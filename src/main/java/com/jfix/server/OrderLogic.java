package com.jfix.server;

import java.util.concurrent.atomic.AtomicLong;

import com.jfix.core.FixHandler;
import com.jfix.core.FixMessage;
import com.jfix.message.ExecutionReportMessage;
import com.jfix.message.NewOrderSingleMessage;

import lombok.extern.slf4j.Slf4j;

/**
 * Business-layer handler: turns a NewOrderSingle into ExecutionReports. The
 * matching engine is a stub — it acknowledges the order (New), then immediately
 * fills it at the limit price — but it exercises the full session + codec path.
 */
@Slf4j
public final class OrderLogic {
    private static final AtomicLong ORDER_SEQ = new AtomicLong();
    private static final AtomicLong EXEC_SEQ = new AtomicLong();

    private OrderLogic() {
    }

    @FixHandler(NewOrderSingleMessage.class)
    public static void onNewOrderSingle(FixEngine engine, FixMessage message) {
        final FixSession session = engine.sessionFor(message);
        if (session == null) {
            return;
        }
        final NewOrderSingleMessage order = (NewOrderSingleMessage) message;
        final String orderId = "ORD-" + ORDER_SEQ.incrementAndGet();
        log.info("[FIX] Order {} {}x{} @ {} (ClOrdID {})", orderId, sideName(order.getSide()), order.getOrderQty(),
                order.getPrice(), order.getClOrdId());

        // Acknowledge: ExecType=New (0), OrdStatus=New (0), nothing filled yet.
        final ExecutionReportMessage ack = baseReport(order, orderId, '0', '0');
        ack.setLeavesQty(order.getOrderQty());
        ack.setCumQty(0);
        ack.setAvgPx(0);
        engine.send(session, ack);

        // Fill in full: ExecType=Fill (2), OrdStatus=Filled (2).
        final ExecutionReportMessage fill = baseReport(order, orderId, '2', '2');
        fill.setLeavesQty(0);
        fill.setCumQty(order.getOrderQty());
        fill.setAvgPx(order.getPrice());
        fill.setLastPx(order.getPrice());
        fill.setLastQty(order.getOrderQty());
        engine.send(session, fill);
    }

    private static ExecutionReportMessage baseReport(NewOrderSingleMessage order, String orderId, char execType,
            char ordStatus) {
        final ExecutionReportMessage report = new ExecutionReportMessage();
        report.setOrderId(orderId);
        report.setExecId("EXEC-" + EXEC_SEQ.incrementAndGet());
        report.setExecType(execType);
        report.setOrdStatus(ordStatus);
        report.setClOrdId(order.getClOrdId());
        report.setSymbol(order.getSymbol());
        report.setSide(order.getSide());
        return report;
    }

    private static String sideName(char side) {
        return side == '1' ? "BUY" : side == '2' ? "SELL" : "?";
    }
}
