package com.jfix.message;

import com.jfix.core.FixField;
import com.jfix.core.FixMessage;
import com.jfix.core.FixMessageType;
import com.jfix.protocol.Fix;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * BusinessMessageReject (35=j). Rejects an application message that is
 * well-formed at the session layer but cannot be processed by the business layer
 * (unsupported message type, missing business data) — distinct from a
 * session-level Reject (35=3).
 */
@Getter
@Setter
@NoArgsConstructor
@FixMessageType(Fix.MSG_BUSINESS_MESSAGE_REJECT)
public class BusinessMessageRejectMessage extends FixMessage {
    @FixField(tag = Fix.TAG_REF_SEQ_NUM)
    private int refSeqNum;

    @FixField(tag = Fix.TAG_REF_MSG_TYPE, required = true)
    private String refMsgType;

    @FixField(tag = Fix.TAG_BUSINESS_REJECT_REF_ID)
    private String businessRejectRefId;

    @FixField(tag = Fix.TAG_BUSINESS_REJECT_REASON, required = true)
    private int businessRejectReason;

    @FixField(tag = Fix.TAG_TEXT)
    private String text;
}
