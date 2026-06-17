package com.jfix.message;

import com.jfix.core.FixField;
import com.jfix.core.FixMessage;
import com.jfix.core.FixMessageType;
import com.jfix.protocol.Fix;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * OrderCancelReject (35=9). Sent when a cancel or cancel/replace cannot be
 * honored (unknown order, already filled, too late). CxlRejResponseTo: '1'
 * against a cancel, '2' against a cancel/replace.
 */
@Getter
@Setter
@NoArgsConstructor
@FixMessageType(Fix.MSG_ORDER_CANCEL_REJECT)
public class OrderCancelRejectMessage extends FixMessage {
    @FixField(tag = Fix.TAG_ORDER_ID, required = true)
    private String orderId;

    @FixField(tag = Fix.TAG_CL_ORD_ID, required = true)
    private String clOrdId;

    @FixField(tag = Fix.TAG_ORIG_CL_ORD_ID)
    private String origClOrdId;

    @FixField(tag = Fix.TAG_ORD_STATUS, required = true)
    private char ordStatus;

    @FixField(tag = Fix.TAG_CXL_REJ_RESPONSE_TO, required = true)
    private char cxlRejResponseTo;

    @FixField(tag = Fix.TAG_CXL_REJ_REASON)
    private Integer cxlRejReason;

    @FixField(tag = Fix.TAG_TEXT)
    private String text;
}
