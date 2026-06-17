package com.jfix.message;

import com.jfix.core.FixField;
import com.jfix.core.FixMessage;
import com.jfix.core.FixMessageType;
import com.jfix.protocol.Fix;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * NewOrderSingle (35=D). Side: '1' buy, '2' sell. OrdType: '1' market, '2' limit.
 */
@Getter
@Setter
@NoArgsConstructor
@FixMessageType(Fix.MSG_NEW_ORDER_SINGLE)
public class NewOrderSingleMessage extends FixMessage {
    @FixField(tag = Fix.TAG_CL_ORD_ID, required = true)
    private String clOrdId;

    @FixField(tag = Fix.TAG_SYMBOL, required = true)
    private String symbol;

    @FixField(tag = Fix.TAG_SIDE, required = true)
    private char side;

    @FixField(tag = Fix.TAG_ORDER_QTY, required = true)
    private double orderQty;

    @FixField(tag = Fix.TAG_ORD_TYPE, required = true)
    private char ordType;

    @FixField(tag = Fix.TAG_PRICE)
    private double price;
}
