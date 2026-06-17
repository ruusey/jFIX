package com.jfix.brokerage;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import lombok.extern.slf4j.Slf4j;

/**
 * In-memory matching stub. Limit orders rest as working (so cancel / replace /
 * status are meaningful); market orders fill immediately at the limit price.
 * Holds a tiny order book keyed by ClOrdID so cancel/replace can reference live
 * state. This is the default gateway — swap in {@link RestBrokerageGateway} to
 * route real orders.
 */
@Slf4j
public class SimulatedBrokerageGateway implements BrokerageGateway {
    private static final char STATUS_NEW = '0';
    private static final char STATUS_FILLED = '2';
    private static final char STATUS_CANCELED = '4';
    private static final char STATUS_REPLACED = '5';
    private static final char STATUS_REJECTED = '8';

    private final Map<String, OrderState> book = new ConcurrentHashMap<>();
    private final AtomicLong brokerOrderSeq = new AtomicLong();
    private final AtomicLong execSeq = new AtomicLong();

    @Override
    public List<BrokerEvent> placeOrder(BrokerOrder order) {
        final OrderState state = new OrderState();
        state.brokerOrderId = "BRK-" + this.brokerOrderSeq.incrementAndGet();
        state.symbol = order.symbol();
        state.side = order.side();
        state.qty = order.qty();
        state.price = order.price();
        state.leavesQty = order.qty();
        state.ordStatus = STATUS_NEW;
        this.book.put(order.clOrdId(), state);

        final BrokerEvent ack = BrokerEvent.builder()
                .type(BrokerEvent.Type.ACK)
                .brokerOrderId(state.brokerOrderId)
                .execId(nextExecId())
                .ordStatus(STATUS_NEW)
                .leavesQty(state.leavesQty)
                .cumQty(0)
                .avgPx(0)
                .build();

        // Market order: fill the whole quantity at the limit price right away.
        if (order.ordType() == '1') {
            state.cumQty = state.qty;
            state.leavesQty = 0;
            state.ordStatus = STATUS_FILLED;
            final BrokerEvent fill = BrokerEvent.builder()
                    .type(BrokerEvent.Type.FILL)
                    .brokerOrderId(state.brokerOrderId)
                    .execId(nextExecId())
                    .ordStatus(STATUS_FILLED)
                    .leavesQty(0)
                    .cumQty(state.qty)
                    .avgPx(order.price())
                    .lastPx(order.price())
                    .lastQty(state.qty)
                    .build();
            return List.of(ack, fill);
        }
        return List.of(ack);
    }

    @Override
    public List<BrokerEvent> cancelOrder(String origClOrdId, String clOrdId) {
        final OrderState state = this.book.get(origClOrdId);
        if (state == null) {
            return List.of(cancelRejected("Unknown order " + origClOrdId));
        }
        if (state.ordStatus == STATUS_FILLED || state.ordStatus == STATUS_CANCELED) {
            return List.of(cancelRejected("Order " + origClOrdId + " not cancelable (status " + state.ordStatus + ")"));
        }
        state.ordStatus = STATUS_CANCELED;
        state.leavesQty = 0;
        this.book.put(clOrdId, state);
        return List.of(BrokerEvent.builder()
                .type(BrokerEvent.Type.CANCELED)
                .brokerOrderId(state.brokerOrderId)
                .execId(nextExecId())
                .ordStatus(STATUS_CANCELED)
                .leavesQty(0)
                .cumQty(state.cumQty)
                .avgPx(state.avgPx())
                .build());
    }

    @Override
    public List<BrokerEvent> replaceOrder(String origClOrdId, BrokerOrder replacement) {
        final OrderState state = this.book.get(origClOrdId);
        if (state == null) {
            return List.of(cancelRejected("Unknown order " + origClOrdId));
        }
        if (state.ordStatus == STATUS_FILLED || state.ordStatus == STATUS_CANCELED) {
            return List.of(cancelRejected("Order " + origClOrdId + " not replaceable (status " + state.ordStatus + ")"));
        }
        state.qty = replacement.qty();
        state.price = replacement.price();
        state.leavesQty = replacement.qty() - state.cumQty;
        state.ordStatus = STATUS_REPLACED;
        this.book.put(replacement.clOrdId(), state);
        return List.of(BrokerEvent.builder()
                .type(BrokerEvent.Type.REPLACED)
                .brokerOrderId(state.brokerOrderId)
                .execId(nextExecId())
                .ordStatus(STATUS_REPLACED)
                .leavesQty(state.leavesQty)
                .cumQty(state.cumQty)
                .avgPx(state.avgPx())
                .build());
    }

    @Override
    public List<BrokerEvent> queryStatus(String clOrdId) {
        final OrderState state = this.book.get(clOrdId);
        if (state == null) {
            return List.of(BrokerEvent.builder()
                    .type(BrokerEvent.Type.STATUS)
                    .execId(nextExecId())
                    .ordStatus(STATUS_REJECTED)
                    .text("Unknown order " + clOrdId)
                    .build());
        }
        return List.of(BrokerEvent.builder()
                .type(BrokerEvent.Type.STATUS)
                .brokerOrderId(state.brokerOrderId)
                .execId(nextExecId())
                .ordStatus(state.ordStatus)
                .leavesQty(state.leavesQty)
                .cumQty(state.cumQty)
                .avgPx(state.avgPx())
                .build());
    }

    private BrokerEvent cancelRejected(String reason) {
        log.info("[BROKER-SIM] Cancel/replace rejected: {}", reason);
        return BrokerEvent.builder()
                .type(BrokerEvent.Type.CANCEL_REJECTED)
                .execId(nextExecId())
                .ordStatus(STATUS_REJECTED)
                .text(reason)
                .build();
    }

    private String nextExecId() {
        return "EXEC-" + this.execSeq.incrementAndGet();
    }

    private static final class OrderState {
        private String brokerOrderId;
        private String symbol;
        private char side;
        private double qty;
        private double price;
        private double cumQty;
        private double leavesQty;
        private char ordStatus;

        private double avgPx() {
            return this.cumQty > 0 ? this.price : 0;
        }
    }
}
