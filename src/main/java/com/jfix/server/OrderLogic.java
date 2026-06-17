package com.jfix.server;

import java.util.List;

import com.jfix.brokerage.BrokerEvent;
import com.jfix.brokerage.BrokerOrder;
import com.jfix.core.FixHandler;
import com.jfix.core.FixMessage;
import com.jfix.message.ExecutionReportMessage;
import com.jfix.message.NewOrderSingleMessage;
import com.jfix.message.OrderCancelRejectMessage;
import com.jfix.message.OrderCancelReplaceRequestMessage;
import com.jfix.message.OrderCancelRequestMessage;
import com.jfix.message.OrderStatusRequestMessage;
import com.jfix.protocol.Fix;

import lombok.extern.slf4j.Slf4j;

/**
 * Order-management handlers. Each decodes its FIX message into a broker-neutral
 * request, hands it to the {@link com.jfix.brokerage.BrokerageGateway}, and
 * translates the returned {@link BrokerEvent}s back into outbound FIX —
 * ExecutionReport for working/fill/cancel/replace/status, OrderCancelReject when
 * a cancel or replace can't be honored.
 */
@Slf4j
public final class OrderLogic {

    private OrderLogic() {
    }

    @FixHandler(NewOrderSingleMessage.class)
    public static void onNewOrderSingle(FixEngine engine, FixMessage message) {
        final FixSession session = engine.sessionFor(message);
        if (session == null) {
            return;
        }
        final NewOrderSingleMessage order = (NewOrderSingleMessage) message;
        log.info("[FIX] NewOrderSingle {} {}x{} @ {} (ClOrdID {})", order.getSymbol(), sideName(order.getSide()),
                order.getOrderQty(), order.getPrice(), order.getClOrdId());

        final BrokerOrder brokerOrder = new BrokerOrder(order.getClOrdId(), order.getAccount(), order.getSymbol(),
                order.getSide(), order.getOrderQty(), order.getOrdType(), order.getPrice(), order.getTimeInForce());
        final List<BrokerEvent> events = engine.getBrokerage().placeOrder(brokerOrder);

        for (BrokerEvent event : events) {
            engine.send(session, execReport(event, order.getClOrdId(), null, order.getSymbol(), order.getSide()));
        }
    }

    @FixHandler(OrderCancelRequestMessage.class)
    public static void onOrderCancelRequest(FixEngine engine, FixMessage message) {
        final FixSession session = engine.sessionFor(message);
        if (session == null) {
            return;
        }
        final OrderCancelRequestMessage cancel = (OrderCancelRequestMessage) message;
        log.info("[FIX] OrderCancelRequest orig={} new={}", cancel.getOrigClOrdId(), cancel.getClOrdId());

        final List<BrokerEvent> events = engine.getBrokerage().cancelOrder(cancel.getOrigClOrdId(), cancel.getClOrdId());
        for (BrokerEvent event : events) {
            if (event.getType() == BrokerEvent.Type.CANCEL_REJECTED) {
                engine.send(session, cancelReject(event, cancel.getClOrdId(), cancel.getOrigClOrdId(), '1'));
            } else {
                engine.send(session, execReport(event, cancel.getClOrdId(), cancel.getOrigClOrdId(),
                        cancel.getSymbol(), cancel.getSide()));
            }
        }
    }

    @FixHandler(OrderCancelReplaceRequestMessage.class)
    public static void onOrderCancelReplaceRequest(FixEngine engine, FixMessage message) {
        final FixSession session = engine.sessionFor(message);
        if (session == null) {
            return;
        }
        final OrderCancelReplaceRequestMessage replace = (OrderCancelReplaceRequestMessage) message;
        log.info("[FIX] OrderCancelReplaceRequest orig={} new={} qty={} px={}", replace.getOrigClOrdId(),
                replace.getClOrdId(), replace.getOrderQty(), replace.getPrice());

        final BrokerOrder brokerOrder = new BrokerOrder(replace.getClOrdId(), null, replace.getSymbol(),
                replace.getSide(), replace.getOrderQty(), replace.getOrdType(), replace.getPrice(),
                replace.getTimeInForce());
        final List<BrokerEvent> events = engine.getBrokerage().replaceOrder(replace.getOrigClOrdId(), brokerOrder);
        for (BrokerEvent event : events) {
            if (event.getType() == BrokerEvent.Type.CANCEL_REJECTED) {
                engine.send(session, cancelReject(event, replace.getClOrdId(), replace.getOrigClOrdId(), '2'));
            } else {
                engine.send(session, execReport(event, replace.getClOrdId(), replace.getOrigClOrdId(),
                        replace.getSymbol(), replace.getSide()));
            }
        }
    }

    @FixHandler(OrderStatusRequestMessage.class)
    public static void onOrderStatusRequest(FixEngine engine, FixMessage message) {
        final FixSession session = engine.sessionFor(message);
        if (session == null) {
            return;
        }
        final OrderStatusRequestMessage status = (OrderStatusRequestMessage) message;
        log.info("[FIX] OrderStatusRequest ClOrdID={}", status.getClOrdId());

        final List<BrokerEvent> events = engine.getBrokerage().queryStatus(status.getClOrdId());
        for (BrokerEvent event : events) {
            engine.send(session, execReport(event, status.getClOrdId(), null, status.getSymbol(), status.getSide()));
        }
    }

    private static ExecutionReportMessage execReport(BrokerEvent event, String clOrdId, String origClOrdId,
            String symbol, char side) {
        final ExecutionReportMessage report = new ExecutionReportMessage();
        report.setOrderId(event.getBrokerOrderId() == null ? "UNKNOWN" : event.getBrokerOrderId());
        report.setExecId(event.getExecId());
        report.setExecTransType('0');
        report.setExecType(execTypeFor(event.getType()));
        report.setOrdStatus(event.getOrdStatus());
        report.setClOrdId(clOrdId);
        report.setOrigClOrdId(origClOrdId);
        report.setSymbol(symbol);
        report.setSide(side);
        report.setLeavesQty(event.getLeavesQty());
        report.setCumQty(event.getCumQty());
        report.setAvgPx(event.getAvgPx());
        report.setLastPx(event.getLastPx());
        report.setLastQty(event.getLastQty());
        report.setTransactTime(Fix.now());
        report.setText(event.getText());
        if (event.getRejectReason() != null) {
            report.setOrdRejReason(event.getRejectReason());
        }
        return report;
    }

    private static OrderCancelRejectMessage cancelReject(BrokerEvent event, String clOrdId, String origClOrdId,
            char responseTo) {
        final OrderCancelRejectMessage reject = new OrderCancelRejectMessage();
        reject.setOrderId(event.getBrokerOrderId() == null ? "NONE" : event.getBrokerOrderId());
        reject.setClOrdId(clOrdId);
        reject.setOrigClOrdId(origClOrdId);
        reject.setOrdStatus(event.getOrdStatus());
        reject.setCxlRejResponseTo(responseTo);
        reject.setText(event.getText());
        return reject;
    }

    /** Map a broker event to a FIX ExecType (150). */
    private static char execTypeFor(BrokerEvent.Type type) {
        return switch (type) {
            case ACK -> '0';          // New
            case PARTIAL_FILL -> '1'; // Partial fill
            case FILL -> '2';         // Fill
            case CANCELED -> '4';     // Canceled
            case REPLACED -> '5';     // Replaced
            case STATUS -> '3';       // Order status
            case REJECTED -> '8';     // Rejected
            case CANCEL_REJECTED -> '8';
        };
    }

    private static String sideName(char side) {
        return side == '1' ? "BUY" : side == '2' ? "SELL" : "?";
    }
}
