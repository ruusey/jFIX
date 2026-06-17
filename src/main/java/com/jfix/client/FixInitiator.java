package com.jfix.client;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.concurrent.atomic.AtomicInteger;

import com.jfix.core.FixCodec;
import com.jfix.core.FixFrameBuffer;
import com.jfix.core.FixMessage;
import com.jfix.message.BusinessMessageRejectMessage;
import com.jfix.message.ExecutionReportMessage;
import com.jfix.message.HeartbeatMessage;
import com.jfix.message.LogonMessage;
import com.jfix.message.LogoutMessage;
import com.jfix.message.NewOrderSingleMessage;
import com.jfix.message.OrderCancelRejectMessage;
import com.jfix.message.OrderCancelReplaceRequestMessage;
import com.jfix.message.OrderCancelRequestMessage;
import com.jfix.message.OrderStatusRequestMessage;
import com.jfix.message.TestRequestMessage;
import com.jfix.protocol.Fix;

import lombok.extern.slf4j.Slf4j;

/**
 * A minimal FIX initiator (client) for the demo. Blocking sockets are fine here
 * — one connection, no fan-out — but it reuses the exact same {@link FixCodec}
 * and {@link FixFrameBuffer} the acceptor uses, proving the wire format is
 * shared. It logs on, fires a single order, answers TestRequests, heartbeats,
 * then logs out.
 */
@Slf4j
public class FixInitiator {

    private final String host;
    private final int port;
    private final String senderCompId;
    private final String targetCompId;
    private final int heartBtInt;

    private final AtomicInteger outgoingSeqNum = new AtomicInteger(1);
    private final FixFrameBuffer frameBuffer = new FixFrameBuffer();
    private final Object writeLock = new Object();

    private Socket socket;
    private OutputStream out;
    private volatile boolean running = false;
    private volatile boolean loggedOn = false;

    public FixInitiator(String host, int port, String senderCompId, String targetCompId, int heartBtInt) {
        this.host = host;
        this.port = port;
        this.senderCompId = senderCompId;
        this.targetCompId = targetCompId;
        this.heartBtInt = heartBtInt;
    }

    public void connect() throws Exception {
        FixCodec.initialize();
        this.socket = new Socket();
        this.socket.setTcpNoDelay(true);
        this.socket.connect(new InetSocketAddress(this.host, this.port), 5000);
        this.out = this.socket.getOutputStream();
        this.running = true;

        final Thread reader = new Thread(this::readLoop, "fix-client-read");
        reader.setDaemon(true);
        reader.start();

        final Thread heartbeat = new Thread(this::heartbeatLoop, "fix-client-heartbeat");
        heartbeat.setDaemon(true);
        heartbeat.start();

        final LogonMessage logon = new LogonMessage();
        logon.setHeartBtInt(this.heartBtInt);
        this.send(logon);
    }

    public void sendOrder(String clOrdId, String symbol, char side, double qty, double price) {
        final NewOrderSingleMessage order = new NewOrderSingleMessage();
        order.setClOrdId(clOrdId);
        order.setSymbol(symbol);
        order.setSide(side);
        order.setOrderQty(qty);
        order.setOrdType('2');
        order.setPrice(price);
        order.setTransactTime(Fix.now());
        this.send(order);
    }

    public void sendCancelReplace(String origClOrdId, String clOrdId, String symbol, char side, double qty,
            double price) {
        final OrderCancelReplaceRequestMessage replace = new OrderCancelReplaceRequestMessage();
        replace.setOrigClOrdId(origClOrdId);
        replace.setClOrdId(clOrdId);
        replace.setSymbol(symbol);
        replace.setSide(side);
        replace.setOrderQty(qty);
        replace.setOrdType('2');
        replace.setPrice(price);
        replace.setTransactTime(Fix.now());
        this.send(replace);
    }

    public void sendCancel(String origClOrdId, String clOrdId, String symbol, char side) {
        final OrderCancelRequestMessage cancel = new OrderCancelRequestMessage();
        cancel.setOrigClOrdId(origClOrdId);
        cancel.setClOrdId(clOrdId);
        cancel.setSymbol(symbol);
        cancel.setSide(side);
        cancel.setTransactTime(Fix.now());
        this.send(cancel);
    }

    public void sendStatusRequest(String clOrdId, String symbol, char side) {
        final OrderStatusRequestMessage status = new OrderStatusRequestMessage();
        status.setClOrdId(clOrdId);
        status.setSymbol(symbol);
        status.setSide(side);
        this.send(status);
    }

    public void logout() {
        if (this.loggedOn) {
            final LogoutMessage logout = new LogoutMessage();
            logout.setText("Client done");
            this.send(logout);
        }
    }

    public void close() {
        this.running = false;
        try {
            if (this.socket != null) {
                this.socket.close();
            }
        } catch (Exception ignored) {
            // closing best-effort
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
        try {
            synchronized (this.writeLock) {
                this.out.write(frame);
                this.out.flush();
            }
            log.info("[CLIENT] OUT {}", Fix.pretty(frame));
        } catch (Exception e) {
            log.error("[CLIENT] Write failed. Reason: {}", e.getMessage());
            this.running = false;
        }
    }

    private void readLoop() {
        final byte[] chunk = new byte[4096];
        try {
            final InputStream in = this.socket.getInputStream();
            while (this.running) {
                final int read = in.read(chunk);
                if (read == -1) {
                    break;
                }
                this.frameBuffer.append(chunk, 0, read);
                byte[] frame;
                while ((frame = this.frameBuffer.next()) != null) {
                    this.handle(frame);
                }
            }
        } catch (Exception e) {
            if (this.running) {
                log.error("[CLIENT] Read loop ended. Reason: {}", e.getMessage());
            }
        }
        this.running = false;
    }

    private void handle(byte[] frame) {
        log.info("[CLIENT] IN  {}", Fix.pretty(frame));
        final FixMessage message = FixCodec.decode(frame);
        if (message == null) {
            return;
        }
        if (message instanceof LogonMessage) {
            this.loggedOn = true;
            log.info("[CLIENT] Logged on to {}", message.getSenderCompId());
        } else if (message instanceof TestRequestMessage test) {
            final HeartbeatMessage heartbeat = new HeartbeatMessage();
            heartbeat.setTestReqId(test.getTestReqId());
            this.send(heartbeat);
        } else if (message instanceof ExecutionReportMessage report) {
            log.info("[CLIENT] ExecutionReport: order {} clOrdId={} execType={} ordStatus={} cumQty={} leavesQty={} avgPx={}",
                    report.getOrderId(), report.getClOrdId(), report.getExecType(), report.getOrdStatus(),
                    report.getCumQty(), report.getLeavesQty(), report.getAvgPx());
        } else if (message instanceof OrderCancelRejectMessage reject) {
            log.info("[CLIENT] OrderCancelReject: clOrdId={} respTo={} text={}", reject.getClOrdId(),
                    reject.getCxlRejResponseTo(), reject.getText());
        } else if (message instanceof BusinessMessageRejectMessage reject) {
            log.info("[CLIENT] BusinessMessageReject: refMsgType={} reason={} text={}", reject.getRefMsgType(),
                    reject.getBusinessRejectReason(), reject.getText());
        } else if (message instanceof LogoutMessage) {
            log.info("[CLIENT] Logout acknowledged — closing");
            this.loggedOn = false;
            this.running = false;
        }
    }

    private void heartbeatLoop() {
        while (this.running) {
            try {
                Thread.sleep(Math.max(1, this.heartBtInt) * 1000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            if (this.running && this.loggedOn) {
                this.send(new HeartbeatMessage());
            }
        }
    }
}
