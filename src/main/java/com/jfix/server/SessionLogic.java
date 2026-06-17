package com.jfix.server;

import com.jfix.core.FixHandler;
import com.jfix.core.FixMessage;
import com.jfix.message.HeartbeatMessage;
import com.jfix.message.LogonMessage;
import com.jfix.message.LogoutMessage;
import com.jfix.message.RejectMessage;
import com.jfix.message.ResendRequestMessage;
import com.jfix.message.SequenceResetMessage;
import com.jfix.message.TestRequestMessage;

import lombok.extern.slf4j.Slf4j;

/**
 * Session-layer message handlers. Static methods with the {@code (FixEngine,
 * FixMessage)} signature, bound by {@code @FixHandler} — the same shape as
 * ServerGameLogic's {@code @PacketHandlerServer} methods.
 */
@Slf4j
public final class SessionLogic {

    private SessionLogic() {
    }

    @FixHandler(LogonMessage.class)
    public static void onLogon(FixEngine engine, FixMessage message) {
        final FixSession session = engine.sessionFor(message);
        if (session == null) {
            return;
        }
        final LogonMessage logon = (LogonMessage) message;
        // Counterparty's SenderCompID is our TargetCompID for the reply.
        session.setTargetCompId(message.getSenderCompId());
        session.setHeartBtInt(logon.getHeartBtInt());
        session.setLoggedOn(true);
        log.info("[FIX] Logon accepted from {} (HeartBtInt={})", message.getSenderCompId(), logon.getHeartBtInt());

        final LogonMessage reply = new LogonMessage();
        reply.setHeartBtInt(logon.getHeartBtInt());
        engine.send(session, reply);
    }

    @FixHandler(HeartbeatMessage.class)
    public static void onHeartbeat(FixEngine engine, FixMessage message) {
        // Receipt already refreshed the liveness clock in the session; nothing else to do.
    }

    @FixHandler(TestRequestMessage.class)
    public static void onTestRequest(FixEngine engine, FixMessage message) {
        final FixSession session = engine.sessionFor(message);
        if (session == null) {
            return;
        }
        final HeartbeatMessage heartbeat = new HeartbeatMessage();
        heartbeat.setTestReqId(((TestRequestMessage) message).getTestReqId());
        engine.send(session, heartbeat);
    }

    @FixHandler(ResendRequestMessage.class)
    public static void onResendRequest(FixEngine engine, FixMessage message) {
        // A real engine replays its persisted outbound store between the
        // requested sequence numbers (or sends a gap-fill SequenceReset). This
        // demo has no store, so it acknowledges the request without replay.
        final ResendRequestMessage resend = (ResendRequestMessage) message;
        log.warn("[FIX] Counterparty requested resend {}..{} — no message store in this demo",
                resend.getBeginSeqNo(), resend.getEndSeqNo());
    }

    @FixHandler(SequenceResetMessage.class)
    public static void onSequenceReset(FixEngine engine, FixMessage message) {
        // The expected-sequence jump already happened in the engine; this is just
        // the business-level acknowledgement hook.
        final SequenceResetMessage reset = (SequenceResetMessage) message;
        log.info("[FIX] SequenceReset processed: newSeqNo={} gapFill={}", reset.getNewSeqNo(), reset.isGapFill());
    }

    @FixHandler(RejectMessage.class)
    public static void onReject(FixEngine engine, FixMessage message) {
        final RejectMessage reject = (RejectMessage) message;
        log.warn("[FIX] Session-level Reject for refSeqNum {}: {}", reject.getRefSeqNum(), reject.getText());
    }

    @FixHandler(LogoutMessage.class)
    public static void onLogout(FixEngine engine, FixMessage message) {
        final FixSession session = engine.sessionFor(message);
        if (session == null) {
            return;
        }
        log.info("[FIX] Logout from {}: {}", message.getSenderCompId(), ((LogoutMessage) message).getText());
        if (session.isLoggedOn()) {
            engine.send(session, new LogoutMessage());
        }
        session.setLoggedOn(false);
        session.setShutdownProcessing(true);
    }
}
