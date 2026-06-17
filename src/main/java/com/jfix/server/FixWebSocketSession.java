package com.jfix.server;

import java.nio.ByteBuffer;

import org.java_websocket.WebSocket;

import lombok.extern.slf4j.Slf4j;

/**
 * A FIX session whose transport is a WebSocket instead of a SocketChannel —
 * ported from WebSocketClientSession. Inbound frames are injected into the same
 * {@link com.jfix.core.FixCodec} pipeline, so the engine processes WS and TCP
 * clients identically. FIX-over-WebSocket is a real deployment shape for
 * browser-based trading front-ends.
 */
@Slf4j
public class FixWebSocketSession extends FixSession {
    private final WebSocket connection;

    public FixWebSocketSession(WebSocket connection, String clientKey, String senderCompId) {
        super(null, clientKey, senderCompId);
        this.connection = connection;
    }

    @Override
    public boolean flushWrites() {
        try {
            byte[] frame;
            while ((frame = this.getWriteQueue().poll()) != null) {
                if (this.connection.isOpen()) {
                    this.connection.send(frame);
                }
            }
            return true;
        } catch (Exception e) {
            log.error("[FIX-WS] Write failed for {}. Reason: {}", this.getClientKey(), e.getMessage());
            this.setShutdownProcessing(true);
            return true;
        }
    }

    @Override
    public boolean isConnected() {
        return this.connection != null && this.connection.isOpen();
    }

    @Override
    public void close() {
        try {
            if (this.connection != null && this.connection.isOpen()) {
                this.connection.close();
            }
        } catch (Exception e) {
            log.error("[FIX-WS] Failed to close WebSocket for {}. Reason: {}", this.getClientKey(), e.getMessage());
        }
        this.getInboundQueue().clear();
        this.getWriteQueue().clear();
    }

    public void handleWebSocketMessage(ByteBuffer message) {
        final byte[] data = new byte[message.remaining()];
        message.get(data);
        this.injectData(data, 0, data.length);
    }
}
