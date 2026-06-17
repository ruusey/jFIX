package com.jfix.server;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.jfix.brokerage.BrokerageGateway;
import com.jfix.brokerage.SimulatedBrokerageGateway;
import com.jfix.core.FixCodec;
import com.jfix.core.FixHandler;
import com.jfix.core.FixMessage;
import com.jfix.core.FixMessageRegistry;
import com.jfix.message.BusinessMessageRejectMessage;
import com.jfix.message.HeartbeatMessage;
import com.jfix.message.LogonMessage;
import com.jfix.message.LogoutMessage;
import com.jfix.message.ResendRequestMessage;
import com.jfix.message.SequenceResetMessage;
import com.jfix.message.TestRequestMessage;
import com.jfix.protocol.Fix;
import com.jfix.util.TimedWorkerThread;
import com.jfix.util.WorkerThread;

import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

/**
 * The session-layer brain and dispatcher — the FIX counterpart of
 * RealmManagerServer.
 *
 * Mirrors the game server's architecture: a reflection-built handler registry
 * keyed by message type (here MsgType, there packet-id), a fixed-rate
 * {@link TimedWorkerThread} tick that drains each session's inbound queue, and
 * background ticks for housekeeping. It adds the parts a best-effort game
 * protocol never needs: per-direction sequence validation and a Logon/Heartbeat
 * keepalive cycle.
 */
@Slf4j
@Getter
public class FixEngine {
    private static final double PROCESS_TICK_HZ = 200.0;
    private static final double HEARTBEAT_TICK_HZ = 2.0;
    private static final double STATS_TICK_HZ = 0.2;

    private final FixNioServer server;
    private final Map<String, MethodHandle> handlersByMsgType = new HashMap<>();
    private final List<TimedWorkerThread> workers = new ArrayList<>();
    private BrokerageGateway brokerage = new SimulatedBrokerageGateway();
    private volatile boolean shutdown = false;

    public FixEngine(FixNioServer server) {
        this.server = server;
    }

    public void setBrokerage(BrokerageGateway brokerage) {
        this.brokerage = brokerage;
    }

    public void start() {
        FixCodec.initialize();
        this.registerHandlersReflection();

        this.workers.add(new TimedWorkerThread(this::processTick, PROCESS_TICK_HZ));
        this.workers.add(new TimedWorkerThread(this::heartbeatTick, HEARTBEAT_TICK_HZ));
        this.workers.add(new TimedWorkerThread(this::logStats, STATS_TICK_HZ));
        WorkerThread.submitAndForkRun(this.workers.toArray(new Runnable[0]));
    }

    /** Bind every @FixHandler static method to its MsgType — the analog of registerPacketCallbacksReflection. */
    private void registerHandlersReflection() {
        log.info("[FIX] Registering message handlers via reflection");
        final MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        final Set<Method> handlerMethods =
                FixMessageRegistry.CLASSPATH_SCANNER.getMethodsAnnotatedWith(FixHandler.class);
        for (Method method : handlerMethods) {
            try {
                final FixHandler annotation = method.getAnnotation(FixHandler.class);
                final String msgType = FixMessageRegistry.getMsgType(annotation.value());
                if (msgType == null) {
                    log.error("[FIX] Handler {} targets an unregistered message {}", method, annotation.value());
                    continue;
                }
                final MethodHandle handle = lookup.unreflect(method);
                this.handlersByMsgType.put(msgType, handle);
                log.info("[FIX] Bound MsgType {} -> {}.{}", msgType, method.getDeclaringClass().getSimpleName(),
                        method.getName());
            } catch (Exception e) {
                log.error("[FIX] Failed to bind handler {}. Reason: {}", method, e.getMessage());
            }
        }
    }

    private void processTick() {
        for (FixSession session : this.server.getClients().values()) {
            FixMessage message;
            while ((message = session.getInboundQueue().poll()) != null) {
                this.processInbound(session, message);
            }
            if (session.isShutdownProcessing()) {
                this.server.removeSession(session.getClientKey());
            }
        }
    }

    private void processInbound(FixSession session, FixMessage message) {
        log.info("[FIX] IN  {} <- {}", session.getClientKey(), describe(message));
        session.setTestRequestOutstanding(false);

        if (!session.isLoggedOn() && !(message instanceof LogonMessage)) {
            log.warn("[FIX] First message from {} was {} not Logon — dropping session", session.getClientKey(),
                    message.getMsgType());
            this.sendLogout(session, "Logon expected");
            session.setShutdownProcessing(true);
            return;
        }

        // SequenceReset is processed out-of-band: it deliberately jumps the
        // expected inbound sequence rather than being checked against it.
        if (message instanceof SequenceResetMessage reset) {
            if (reset.getNewSeqNo() > session.getExpectedIncomingSeqNum()) {
                log.warn("[FIX] SequenceReset from {} — expected inbound seq now {}", session.getClientKey(),
                        reset.getNewSeqNo());
                session.setExpectedIncomingSeqNum(reset.getNewSeqNo());
            }
            this.dispatch(session, message);
            return;
        }

        final int expected = session.getExpectedIncomingSeqNum();
        final int seq = message.getMsgSeqNum();
        if (seq < expected) {
            if (message.isPossDup()) {
                log.info("[FIX] Ignoring PossDup {} (seq {} < expected {})", message.getMsgType(), seq, expected);
            } else {
                log.warn("[FIX] MsgSeqNum too low from {} (got {}, expected {})", session.getClientKey(), seq,
                        expected);
            }
            return;
        }
        if (seq > expected) {
            // Gap: ask the counterparty to replay. A real acceptor would queue
            // out-of-order messages and reconcile against its store; here we
            // simply request the resend and wait.
            log.warn("[FIX] Gap from {}: got seq {}, expected {} — sending ResendRequest", session.getClientKey(),
                    seq, expected);
            this.sendResendRequest(session, expected);
            return;
        }

        session.setExpectedIncomingSeqNum(expected + 1);
        this.dispatch(session, message);
    }

    private void dispatch(FixSession session, FixMessage message) {
        final MethodHandle handler = this.handlersByMsgType.get(message.getMsgType());
        if (handler == null) {
            log.warn("[FIX] No handler for MsgType {} from {}", message.getMsgType(), session.getClientKey());
            if (session.isLoggedOn()) {
                final BusinessMessageRejectMessage reject = new BusinessMessageRejectMessage();
                reject.setRefSeqNum(message.getMsgSeqNum());
                reject.setRefMsgType(message.getMsgType());
                reject.setBusinessRejectReason(3); // 3 = unsupported message type
                reject.setText("Unsupported message type " + message.getMsgType());
                this.send(session, reject);
            }
            return;
        }
        try {
            handler.invoke(this, message);
        } catch (Throwable t) {
            log.error("[FIX] Handler for {} failed. Reason: {}", message.getMsgType(), t.getMessage(), t);
        }
    }

    /** Stamp the standard header, encode and enqueue. Sequence + write stay atomic per session. */
    public synchronized void send(FixSession session, FixMessage message) {
        message.setBeginString(Fix.BEGIN_STRING);
        message.setSenderCompId(session.getSenderCompId());
        message.setTargetCompId(session.getTargetCompId());
        message.setMsgSeqNum(session.nextOutgoingSeqNum());
        message.setSendingTime(Fix.now());
        final byte[] frame = FixCodec.encode(message);
        session.enqueueWrite(frame);
        session.setLastSentMillis(System.currentTimeMillis());
        log.info("[FIX] OUT {} -> {}", session.getClientKey(), describe(message));
    }

    public FixSession sessionFor(FixMessage message) {
        return this.server.getClients().get(message.getSourceSessionKey());
    }

    private void sendLogout(FixSession session, String text) {
        final LogoutMessage logout = new LogoutMessage();
        logout.setText(text);
        this.send(session, logout);
    }

    private void sendResendRequest(FixSession session, int beginSeqNo) {
        final ResendRequestMessage resend = new ResendRequestMessage();
        resend.setBeginSeqNo(beginSeqNo);
        resend.setEndSeqNo(0);
        this.send(session, resend);
    }

    private void heartbeatTick() {
        final long now = System.currentTimeMillis();
        for (FixSession session : this.server.getClients().values()) {
            if (!session.isLoggedOn() || session.isShutdownProcessing()) {
                continue;
            }
            final long interval = Math.max(1, session.getHeartBtInt()) * 1000L;
            final long sinceReceived = now - session.getLastReceivedMillis();
            final long sinceSent = now - session.getLastSentMillis();

            if (sinceReceived > interval * 2) {
                log.warn("[FIX] {} unresponsive for {}ms — logging out", session.getClientKey(), sinceReceived);
                this.sendLogout(session, "Heartbeat timeout");
                session.setShutdownProcessing(true);
                continue;
            }
            if (sinceReceived > interval && !session.isTestRequestOutstanding()) {
                final TestRequestMessage test = new TestRequestMessage();
                test.setTestReqId("TEST-" + now);
                this.send(session, test);
                session.setTestRequestOutstanding(true);
            }
            if (sinceSent > interval) {
                this.send(session, new HeartbeatMessage());
            }
        }
    }

    private void logStats() {
        for (FixSession session : this.server.getClients().values()) {
            if (!session.isLoggedOn()) {
                continue;
            }
            log.info("[FIX] STATS {} in={}msg/{}B out={}msg/{}B", session.getClientKey(),
                    session.getMessagesIn().get(), session.getBytesRead().get(),
                    session.getMessagesOut().get(), session.getBytesWritten().get());
        }
    }

    private static String describe(FixMessage message) {
        return message.getClass().getSimpleName() + "(seq=" + message.getMsgSeqNum() + ")";
    }

    public void shutdown() {
        this.shutdown = true;
        for (TimedWorkerThread worker : this.workers) {
            worker.setShutdown(true);
        }
    }
}
