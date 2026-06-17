package com.jfix.message;

import com.jfix.core.FixField;
import com.jfix.core.FixMessage;
import com.jfix.core.FixMessageType;
import com.jfix.protocol.Fix;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * OrderCancelRequest (35=F). Identifies the live order by its OrigClOrdID and
 * carries a fresh ClOrdID for the cancel request itself.
 */
@Getter
@Setter
@NoArgsConstructor
@FixMessageType(Fix.MSG_ORDER_CANCEL_REQUEST)
public class OrderCancelRequestMessage extends FixMessage {
    @FixField(tag = Fix.TAG_ORIG_CL_ORD_ID, required = true)
    private String origClOrdId;

    @FixField(tag = Fix.TAG_CL_ORD_ID, required = true)
    private String clOrdId;

    @FixField(tag = Fix.TAG_SYMBOL, required = true)
    private String symbol;

    @FixField(tag = Fix.TAG_SIDE, required = true)
    private char side;

    @FixField(tag = Fix.TAG_ORDER_QTY)
    private double orderQty;

    @FixField(tag = Fix.TAG_TRANSACT_TIME, required = true)
    private String transactTime;
}
