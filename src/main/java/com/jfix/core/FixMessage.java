package com.jfix.core;

import com.jfix.protocol.Fix;

import lombok.Getter;
import lombok.Setter;

/**
 * Base for every FIX message — the counterpart of {@code Packet} in the
 * OpenRealm SDK.
 *
 * Unlike a game Packet, a FIX message always carries a standard session header
 * (SenderCompID/TargetCompID/MsgSeqNum/SendingTime). Those live here on the
 * base; subclasses add only their business body fields via {@code @FixField}.
 */
@Getter
@Setter
public abstract class FixMessage {
    private String beginString = Fix.BEGIN_STRING;
    private int msgSeqNum;
    private String senderCompId;
    private String targetCompId;
    private String sendingTime;
    private boolean possDup;

    /** Set by the receiving session, analogous to Packet.srcIp. */
    private String sourceSessionKey;

    public String getMsgType() {
        return FixMessageRegistry.getMsgType(getClass());
    }
}
