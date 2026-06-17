package com.jfix.server;

import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicLong;

import org.java_websocket.WebSocket;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.server.WebSocketServer;

import lombok.extern.slf4j.Slf4j;

/**
 * Accepts WebSocket connections and registers them as {@link FixWebSocketSession}
 * in the same client map the NIO acceptor uses, so {@link FixEngine} dispatches
 * them through the identical session + codec path. Ported from
 * WebSocketGameServer.
 */
@Slf4j
public class FixWebSocketServer extends WebSocketServer {
    private static final AtomicLong CONNECTION_SEQ = new AtomicLong();

    private final FixNioServer acceptor;

    public FixWebSocketServer(int port, FixNioServer acceptor) {
        super(new InetSocketAddress(port));
        this.acceptor = acceptor;
        this.setReuseAddr(true);
        this.setTcpNoDelay(true);
        log.info("[FIX-WS] WebSocket acceptor created on port {}", port);
    }

    @Override
    public void onOpen(WebSocket conn, ClientHandshake handshake) {
        final String remoteAddr = conn.getRemoteSocketAddress().getAddress().getHostAddress();
        final String clientKey = "ws:" + remoteAddr + "/" + CONNECTION_SEQ.incrementAndGet();
        conn.setAttachment(clientKey);

        final FixWebSocketSession session =
                new FixWebSocketSession(conn, clientKey, this.acceptor.getSenderCompId());
        this.acceptor.getClients().put(clientKey, session);
        this.acceptor.getClientConnectTime().put(clientKey, Instant.now().toEpochMilli());
        log.info("[FIX-WS] Client connected: {}", clientKey);
    }

    @Override
    public void onClose(WebSocket conn, int code, String reason, boolean remote) {
        final String clientKey = conn.getAttachment();
        if (clientKey != null) {
            final FixSession session = this.acceptor.getClients().get(clientKey);
            if (session != null) {
                session.setShutdownProcessing(true);
            }
            log.info("[FIX-WS] Closed: {} (code={}, remote={})", clientKey, code, remote);
        }
    }

    @Override
    public void onMessage(WebSocket conn, ByteBuffer message) {
        final String clientKey = conn.getAttachment();
        if (clientKey == null) {
            return;
        }
        final FixSession session = this.acceptor.getClients().get(clientKey);
        if (session instanceof FixWebSocketSession webSocketSession) {
            webSocketSession.handleWebSocketMessage(message);
        }
    }

    @Override
    public void onMessage(WebSocket conn, String message) {
        // Browser clients may send FIX as a text frame; route it through the same pipeline.
        final String clientKey = conn.getAttachment();
        if (clientKey == null) {
            return;
        }
        final FixSession session = this.acceptor.getClients().get(clientKey);
        if (session instanceof FixWebSocketSession webSocketSession) {
            webSocketSession.handleWebSocketMessage(ByteBuffer.wrap(message.getBytes(StandardCharsets.US_ASCII)));
        }
    }

    @Override
    public void onError(WebSocket conn, Exception ex) {
        if (conn != null) {
            final String clientKey = conn.getAttachment();
            log.error("[FIX-WS] Error for {}: {}", clientKey, ex.getMessage());
            if (clientKey != null) {
                final FixSession session = this.acceptor.getClients().get(clientKey);
                if (session != null) {
                    session.setShutdownProcessing(true);
                }
            }
        } else {
            log.error("[FIX-WS] Server error: {}", ex.getMessage());
        }
    }

    @Override
    public void onStart() {
        log.info("[FIX-WS] WebSocket acceptor started on port {}", this.getPort());
    }
}
