package com.jfix.server;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SocketChannel;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicLong;

import com.jfix.core.FixCodec;
import com.jfix.core.FixFrameBuffer;
import com.jfix.core.FixMessage;

import lombok.Data;
import lombok.extern.slf4j.Slf4j;

/**
 * Per-connection state and I/O — the FIX counterpart of ClientSession.
 *
 * Same shape as the game session (non-blocking read into a rolling buffer, a
 * decoded-message inbound queue, a byte-frame write queue with partial-write
 * carry-over, the bandwidth counters). The added members are the FIX session
 * layer: negotiated CompIDs, per-direction sequence numbers, heartbeat clocks.
 *
 * Subclassed by {@link FixWebSocketSession}, which feeds frames in via
 * {@link #injectData} instead of {@link #readFromChannel} — exactly how
 * WebSocketClientSession bridges into the game packet pipeline.
 */
@Slf4j
@Data
public class FixSession {
    private static final int READ_BUFFER_SIZE = 8192;

    private final SocketChannel channel;
    private final String clientKey;

    private boolean shutdownProcessing = false;
    private boolean loggedOn = false;

    private final FixFrameBuffer frameBuffer = new FixFrameBuffer();
    private final ByteBuffer readBuffer = ByteBuffer.allocateDirect(READ_BUFFER_SIZE);
    private final Queue<FixMessage> inboundQueue = new ConcurrentLinkedQueue<>();
    private final Queue<byte[]> writeQueue = new ConcurrentLinkedQueue<>();
    private ByteBuffer pendingWrite = null;

    // FIX session identity. From this acceptor's view, senderCompId is ours.
    private String senderCompId;
    private String targetCompId;
    private int heartBtInt = 30;

    // Sequence numbers are per-direction and 1-based. A production engine
    // persists these so they survive a restart and can drive message replay;
    // this demo keeps them in memory only.
    private int outgoingSeqNum = 1;
    private int expectedIncomingSeqNum = 1;

    private long lastReceivedMillis = System.currentTimeMillis();
    private long lastSentMillis = System.currentTimeMillis();
    private boolean testRequestOutstanding = false;

    // True on-the-wire byte/message counters, mirroring ClientSession's
    // sharedBytes tracking.
    private final AtomicLong bytesRead = new AtomicLong();
    private final AtomicLong bytesWritten = new AtomicLong();
    private final AtomicLong messagesIn = new AtomicLong();
    private final AtomicLong messagesOut = new AtomicLong();

    public FixSession(SocketChannel channel, String clientKey, String senderCompId) {
        this.channel = channel;
        this.clientKey = clientKey;
        this.senderCompId = senderCompId;
    }

    public void readFromChannel() throws IOException {
        this.readBuffer.clear();
        final int read = this.channel.read(this.readBuffer);
        if (read == -1) {
            this.shutdownProcessing = true;
            return;
        }
        if (read > 0) {
            this.readBuffer.flip();
            final byte[] chunk = new byte[this.readBuffer.remaining()];
            this.readBuffer.get(chunk);
            this.injectData(chunk, 0, chunk.length);
        }
    }

    /** Feed raw bytes into the frame buffer and parse — the path WebSocket frames take. */
    public void injectData(byte[] data, int offset, int length) {
        this.bytesRead.addAndGet(length);
        this.frameBuffer.append(data, offset, length);
        this.lastReceivedMillis = System.currentTimeMillis();
        this.parseMessages();
    }

    protected void parseMessages() {
        byte[] frame;
        while ((frame = this.frameBuffer.next()) != null) {
            try {
                final FixMessage message = FixCodec.decode(frame);
                if (message != null) {
                    message.setSourceSessionKey(this.clientKey);
                    this.inboundQueue.add(message);
                    this.messagesIn.incrementAndGet();
                }
            } catch (Exception e) {
                log.error("[FIX] Failed to parse frame from {}. Reason: {}", this.clientKey, e.getMessage());
            }
        }
    }

    public int nextOutgoingSeqNum() {
        return this.outgoingSeqNum++;
    }

    public void enqueueWrite(byte[] frame) {
        this.writeQueue.add(frame);
        this.bytesWritten.addAndGet(frame.length);
        this.messagesOut.incrementAndGet();
    }

    public boolean flushWrites() {
        try {
            if (this.pendingWrite != null) {
                this.channel.write(this.pendingWrite);
                if (this.pendingWrite.hasRemaining()) {
                    return false;
                }
                this.pendingWrite = null;
            }
            byte[] frame;
            while ((frame = this.writeQueue.poll()) != null) {
                final ByteBuffer buffer = ByteBuffer.wrap(frame);
                this.channel.write(buffer);
                if (buffer.hasRemaining()) {
                    this.pendingWrite = buffer;
                    return false;
                }
            }
            return true;
        } catch (IOException e) {
            log.error("[FIX] Write failed for {}. Reason: {}", this.clientKey, e.getMessage());
            this.shutdownProcessing = true;
            return true;
        }
    }

    public boolean isConnected() {
        return this.channel != null && this.channel.isOpen() && this.channel.isConnected();
    }

    public void close() {
        try {
            if (this.channel != null && this.channel.isOpen()) {
                this.channel.close();
            }
        } catch (IOException e) {
            log.error("[FIX] Failed to close channel for {}. Reason: {}", this.clientKey, e.getMessage());
        }
        this.inboundQueue.clear();
        this.writeQueue.clear();
        this.pendingWrite = null;
    }
}
