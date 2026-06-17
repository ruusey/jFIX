package com.jfix.server;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.StandardSocketOptions;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.time.Instant;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import com.jfix.util.WorkerThread;

import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

/**
 * NIO selector accept loop, a write-flush thread, and a pre-Logon timeout reaper
 * — ported from the OpenRealm NioServer. The transport is protocol-agnostic;
 * only the session type changes (FixSession instead of ClientSession). The
 * reaper drops connections that open a socket but never send a Logon, the FIX
 * analog of the game server pruning sockets that never finish the handshake.
 */
@Slf4j
@Getter
public class FixNioServer implements Runnable {
    private static final AtomicLong CONNECTION_SEQ = new AtomicLong();
    private static final long LOGON_TIMEOUT_MILLIS = 10_000;

    private final int port;
    private final String senderCompId;
    private final Map<String, FixSession> clients = new ConcurrentHashMap<>();
    private final Map<String, Long> clientConnectTime = new ConcurrentHashMap<>();

    private ServerSocketChannel serverChannel;
    private Selector selector;
    private volatile boolean shutdown = false;

    public FixNioServer(int port, String senderCompId) {
        this.port = port;
        this.senderCompId = senderCompId;
        try {
            this.serverChannel = ServerSocketChannel.open();
            this.serverChannel.configureBlocking(false);
            this.serverChannel.bind(new InetSocketAddress(port));
            this.selector = Selector.open();
            this.serverChannel.register(this.selector, SelectionKey.OP_ACCEPT);
            log.info("[FIX] Acceptor {} listening on port {}", senderCompId, port);
        } catch (Exception e) {
            log.error("[FIX] Failed to bind acceptor on port {}. Reason: {}", port, e.getMessage());
            throw new IllegalStateException(e);
        }
    }

    @Override
    public void run() {
        WorkerThread.submitAndForkRun(this::writeLoop, this::timeoutReaper);

        while (!this.shutdown) {
            try {
                this.selector.select(50);
                final Iterator<SelectionKey> keys = this.selector.selectedKeys().iterator();
                while (keys.hasNext()) {
                    final SelectionKey key = keys.next();
                    keys.remove();
                    if (!key.isValid()) {
                        continue;
                    }
                    if (key.isAcceptable()) {
                        this.handleAccept();
                    } else if (key.isReadable()) {
                        this.handleRead(key);
                    }
                }
            } catch (Exception e) {
                log.error("[FIX] Selector loop error. Reason: {}", e.getMessage());
            }
        }

        try {
            this.selector.close();
            this.serverChannel.close();
        } catch (IOException e) {
            log.error("[FIX] Failed to close acceptor. Reason: {}", e.getMessage());
        }
    }

    private void writeLoop() {
        while (!this.shutdown) {
            boolean didWork = false;
            for (FixSession session : this.clients.values()) {
                if (session.isShutdownProcessing()) {
                    continue;
                }
                if (!session.getWriteQueue().isEmpty() || session.getPendingWrite() != null) {
                    session.flushWrites();
                    didWork = true;
                }
            }
            if (!didWork) {
                sleepQuietly(1);
            }
        }
    }

    private void timeoutReaper() {
        while (!this.shutdown) {
            final Set<String> toRemove = new HashSet<>();
            final long now = Instant.now().toEpochMilli();
            for (Map.Entry<String, FixSession> entry : this.clients.entrySet()) {
                final Long connectTime = this.clientConnectTime.get(entry.getKey());
                if (connectTime == null) {
                    continue;
                }
                if (now - connectTime > LOGON_TIMEOUT_MILLIS && !entry.getValue().isLoggedOn()) {
                    toRemove.add(entry.getKey());
                }
            }
            for (String key : toRemove) {
                log.info("[FIX] Reaping connection {} — no Logon within {}ms", key, LOGON_TIMEOUT_MILLIS);
                this.removeSession(key);
            }
            sleepQuietly(250);
        }
    }

    private void handleAccept() throws IOException {
        final SocketChannel channel = this.serverChannel.accept();
        if (channel == null) {
            return;
        }
        channel.configureBlocking(false);
        channel.setOption(StandardSocketOptions.TCP_NODELAY, true);

        final String remoteAddr = channel.socket().getInetAddress().getHostAddress();
        final String clientKey = remoteAddr + "/" + CONNECTION_SEQ.incrementAndGet();
        final FixSession session = new FixSession(channel, clientKey, this.senderCompId);
        this.clients.put(clientKey, session);
        this.clientConnectTime.put(clientKey, Instant.now().toEpochMilli());
        channel.register(this.selector, SelectionKey.OP_READ, session);
        log.info("[FIX] Accepted connection from {}, sessionKey={}", remoteAddr, clientKey);
    }

    private void handleRead(SelectionKey key) {
        final FixSession session = (FixSession) key.attachment();
        if (session == null || session.isShutdownProcessing()) {
            key.cancel();
            return;
        }
        try {
            session.readFromChannel();
            if (session.isShutdownProcessing()) {
                key.cancel();
            }
        } catch (IOException e) {
            log.error("[FIX] Read error for {}. Reason: {}", session.getClientKey(), e.getMessage());
            session.setShutdownProcessing(true);
            key.cancel();
        }
    }

    public void removeSession(String clientKey) {
        final FixSession session = this.clients.remove(clientKey);
        this.clientConnectTime.remove(clientKey);
        if (session != null) {
            session.setShutdownProcessing(true);
            session.close();
        }
    }

    public void shutdown() {
        this.shutdown = true;
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
