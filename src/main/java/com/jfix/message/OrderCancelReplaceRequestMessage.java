package com.jfix.message;

import com.jfix.core.FixField;
import com.jfix.core.FixMessage;
import com.jfix.core.FixMessageType;
import com.jfix.protocol.Fix;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * OrderCancelReplaceRequest (35=G) — "cancel/replace", i.e. amend a live order's
 * quantity, price, or time-in-force in one atomic request.
 */
@Getter
@Setter
@NoArgsConstructor
@FixMessageType(Fix.MSG_ORDER_CANCEL_REPLACE_REQUEST)
public class OrderCancelReplaceRequestMessage extends FixMessage {
    @FixField(tag = Fix.TAG_ORIG_CL_ORD_ID, required = true)
    private String origClOrdId;

    @FixField(tag = Fix.TAG_CL_ORD_ID, required = true)
    private String clOrdId;

    @FixField(tag = Fix.TAG_HANDL_INST, required = true)
    private char handlInst = '1';

    @FixField(tag = Fix.TAG_SYMBOL, required = true)
    private String symbol;

    @FixField(tag = Fix.TAG_SIDE, required = true)
    private char side;

    @FixField(tag = Fix.TAG_TRANSACT_TIME, required = true)
    private String transactTime;

    @FixField(tag = Fix.TAG_ORDER_QTY, required = true)
    private double orderQty;

    @FixField(tag = Fix.TAG_ORD_TYPE, required = true)
    private char ordType;

    @FixField(tag = Fix.TAG_PRICE)
    private double price;

    @FixField(tag = Fix.TAG_TIME_IN_FORCE)
    private char timeInForce = '0';
}
