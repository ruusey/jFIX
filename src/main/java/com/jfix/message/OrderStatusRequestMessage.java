package com.jfix.message;

import com.jfix.core.FixField;
import com.jfix.core.FixMessage;
import com.jfix.core.FixMessageType;
import com.jfix.protocol.Fix;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * OrderStatusRequest (35=H). Asks the counterparty to re-send the current state
 * of a working order as an ExecutionReport (ExecType '3' Status).
 */
@Getter
@Setter
@NoArgsConstructor
@FixMessageType(Fix.MSG_ORDER_STATUS_REQUEST)
public class OrderStatusRequestMessage extends FixMessage {
    @FixField(tag = Fix.TAG_CL_ORD_ID, required = true)
    private String clOrdId;

    @FixField(tag = Fix.TAG_SYMBOL, required = true)
    private String symbol;

    @FixField(tag = Fix.TAG_SIDE, required = true)
    private char side;
}
