package com.jfix.message;

import com.jfix.core.FixField;
import com.jfix.core.FixMessage;
import com.jfix.core.FixMessageType;
import com.jfix.protocol.Fix;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * ExecutionReport (35=8). ExecType/OrdStatus: '0' New, '1' PartialFill,
 * '2' Fill, '8' Rejected.
 */
@Getter
@Setter
@NoArgsConstructor
@FixMessageType(Fix.MSG_EXECUTION_REPORT)
public class ExecutionReportMessage extends FixMessage {
    @FixField(tag = Fix.TAG_ORDER_ID, required = true)
    private String orderId;

    @FixField(tag = Fix.TAG_EXEC_ID, required = true)
    private String execId;

    /** FIX 4.2 required: '0' New, '1' Cancel, '2' Correct, '3' Status. */
    @FixField(tag = Fix.TAG_EXEC_TRANS_TYPE, required = true)
    private char execTransType = '0';

    @FixField(tag = Fix.TAG_EXEC_TYPE, required = true)
    private char execType;

    @FixField(tag = Fix.TAG_ORD_STATUS, required = true)
    private char ordStatus;

    @FixField(tag = Fix.TAG_ORD_REJ_REASON)
    private Integer ordRejReason;

    @FixField(tag = Fix.TAG_CL_ORD_ID)
    private String clOrdId;

    @FixField(tag = Fix.TAG_ORIG_CL_ORD_ID)
    private String origClOrdId;

    @FixField(tag = Fix.TAG_TRANSACT_TIME)
    private String transactTime;

    @FixField(tag = Fix.TAG_SYMBOL, required = true)
    private String symbol;

    @FixField(tag = Fix.TAG_SIDE, required = true)
    private char side;

    @FixField(tag = Fix.TAG_LEAVES_QTY, required = true)
    private double leavesQty;

    @FixField(tag = Fix.TAG_CUM_QTY, required = true)
    private double cumQty;

    @FixField(tag = Fix.TAG_AVG_PX, required = true)
    private double avgPx;

    @FixField(tag = Fix.TAG_LAST_PX)
    private double lastPx;

    @FixField(tag = Fix.TAG_LAST_QTY)
    private double lastQty;

    @FixField(tag = Fix.TAG_TEXT)
    private String text;
}
