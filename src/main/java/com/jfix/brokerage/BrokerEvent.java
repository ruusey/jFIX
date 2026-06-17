package com.jfix.brokerage;

import lombok.Builder;
import lombok.Getter;

/**
 * A normalized event from the brokerage (order accepted, filled, canceled,
 * rejected…). The FIX layer translates each of these into an ExecutionReport or
 * OrderCancelReject — the gateway itself stays protocol-free.
 */
@Getter
@Builder
public class BrokerEvent {
    public enum Type {
        ACK, PARTIAL_FILL, FILL, CANCELED, REPLACED, REJECTED, CANCEL_REJECTED, STATUS
    }

    private final Type type;
    private final String brokerOrderId;
    private final String execId;
    private final char ordStatus;
    private final double cumQty;
    private final double leavesQty;
    private final double avgPx;
    private final double lastPx;
    private final double lastQty;
    private final Integer rejectReason;
    private final String text;
}
