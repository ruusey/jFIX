package com.jfix.client;

import java.net.URI;
import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicInteger;

import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;

import com.jfix.core.FixCodec;
import com.jfix.core.FixFrameBuffer;
import com.jfix.core.FixMessage;
import com.jfix.message.ExecutionReportMessage;
import com.jfix.message.HeartbeatMessage;
import com.jfix.message.LogonMessage;
import com.jfix.message.LogoutMessage;
import com.jfix.message.NewOrderSingleMessage;
import com.jfix.message.TestRequestMessage;
import com.jfix.protocol.Fix;

import lombok.extern.slf4j.Slf4j;

/**
 * FIX initiator over a WebSocket transport — the browser-style counterpart of
 * {@link FixInitiator}. It sends each FIX message as one binary WebSocket frame
 * but reuses the identical {@link FixCodec} and {@link FixFrameBuffer}, so the
 * server's {@link com.jfix.server.FixWebSocketSession} decodes it on the same
 * pipeline as a TCP client.
 */
@Slf4j
public class FixWebSocketInitiator extends WebSocketClient {

    private final String senderCompId;
    private final String targetCompId;
    private final int heartBtInt;

    private final AtomicInteger outgoingSeqNum = new AtomicInteger(1);
    private final FixFrameBuffer frameBuffer = new FixFrameBuffer();
    private volatile boolean loggedOn = false;

    public FixWebSocketInitiator(URI serverUri, String senderCompId, String targetCompId, int heartBtInt) {
        super(serverUri);
        this.senderCompId = senderCompId;
        this.targetCompId = targetCompId;
        this.heartBtInt = heartBtInt;
        FixCodec.initialize();
    }

    @Override
    public void onOpen(ServerHandshake handshake) {
        log.info("[WS-CLIENT] Connected to {}", this.getURI());
        final LogonMessage logon = new LogonMessage();
        logon.setHeartBtInt(this.heartBtInt);
        this.send(logon);

        final Thread heartbeat = new Thread(this::heartbeatLoop, "fix-ws-client-heartbeat");
        heartbeat.setDaemon(true);
        heartbeat.start();
    }

    @Override
    public void onMessage(ByteBuffer bytes) {
        final byte[] chunk = new byte[bytes.remaining()];
        bytes.get(chunk);
        this.frameBuffer.append(chunk, 0, chunk.length);
        byte[] frame;
        while ((frame = this.frameBuffer.next()) != null) {
            this.handle(frame);
        }
    }

    @Override
    public void onMessage(String message) {
        // Server speaks binary FIX frames; nothing to do for text.
    }

    @Override
    public void onClose(int code, String reason, boolean remote) {
        log.info("[WS-CLIENT] Closed (code={}, remote={}, reason={})", code, remote, reason);
        this.loggedOn = false;
    }

    @Override
    public void onError(Exception ex) {
        log.error("[WS-CLIENT] Error: {}", ex.getMessage());
    }

    public void sendOrder(String clOrdId, String symbol, char side, double qty, double price) {
        final NewOrderSingleMessage order = new NewOrderSingleMessage();
        order.setClOrdId(clOrdId);
        order.setSymbol(symbol);
        order.setSide(side);
        order.setOrderQty(qty);
        order.setOrdType('2');
        order.setPrice(price);
        this.send(order);
    }

    public void logout() {
        if (this.loggedOn) {
            final LogoutMessage logout = new LogoutMessage();
            logout.setText("WS client done");
            this.send(logout);
        }
    }

    public boolean isLoggedOn() {
        return this.loggedOn;
    }

    private void send(FixMessage message) {
        message.setBeginString(Fix.BEGIN_STRING);
        message.setSenderCompId(this.senderCompId);
        message.setTargetCompId(this.targetCompId);
        message.setMsgSeqNum(this.outgoingSeqNum.getAndIncrement());
        message.setSendingTime(Fix.now());
        final byte[] frame = FixCodec.encode(message);
        if (this.isOpen()) {
            this.send(frame);
            log.info("[WS-CLIENT] OUT {}", Fix.pretty(frame));
        }
    }

    private void handle(byte[] frame) {
        log.info("[WS-CLIENT] IN  {}", Fix.pretty(frame));
        final FixMessage message = FixCodec.decode(frame);
        if (message == null) {
            return;
        }
        if (message instanceof LogonMessage) {
            this.loggedOn = true;
            log.info("[WS-CLIENT] Logged on to {}", message.getSenderCompId());
        } else if (message instanceof TestRequestMessage test) {
            final HeartbeatMessage heartbeat = new HeartbeatMessage();
            heartbeat.setTestReqId(test.getTestReqId());
            this.send(heartbeat);
        } else if (message instanceof ExecutionReportMessage report) {
            log.info("[WS-CLIENT] ExecutionReport: order {} execType={} ordStatus={} cumQty={} avgPx={}",
                    report.getOrderId(), report.getExecType(), report.getOrdStatus(), report.getCumQty(),
                    report.getAvgPx());
        } else if (message instanceof LogoutMessage) {
            log.info("[WS-CLIENT] Logout acknowledged — closing");
            this.loggedOn = false;
            this.close();
        }
    }

    private void heartbeatLoop() {
        while (this.isOpen()) {
            try {
                Thread.sleep(Math.max(1, this.heartBtInt) * 1000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            if (this.isOpen() && this.loggedOn) {
                this.send(new HeartbeatMessage());
            }
        }
    }
}
