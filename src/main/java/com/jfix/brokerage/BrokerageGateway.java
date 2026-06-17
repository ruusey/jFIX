package com.jfix.brokerage;

import java.util.List;

/**
 * The dispatch seam between the FIX engine and an actual brokerage.
 *
 * Order handlers decode a FIX message into a {@link BrokerOrder} and call one of
 * these methods; the returned {@link BrokerEvent}s are translated back into
 * outbound FIX (ExecutionReport / OrderCancelReject). Swap
 * {@link SimulatedBrokerageGateway} for {@link RestBrokerageGateway} (or your
 * own) to route real orders.
 *
 * Returning a list models the synchronous demo path. A real venue is
 * asynchronous — fills arrive seconds or hours later — so a production gateway
 * would instead push events to a listener that the engine turns into
 * unsolicited ExecutionReports. The translation in OrderLogic is identical
 * either way.
 */
public interface BrokerageGateway {
    List<BrokerEvent> placeOrder(BrokerOrder order);

    List<BrokerEvent> cancelOrder(String origClOrdId, String clOrdId);

    List<BrokerEvent> replaceOrder(String origClOrdId, BrokerOrder replacement);

    List<BrokerEvent> queryStatus(String clOrdId);
}
