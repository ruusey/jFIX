package com.jfix.brokerage;

/**
 * A broker-neutral order, decoded from a FIX NewOrderSingle / CancelReplace and
 * handed to a {@link BrokerageGateway}. Keeping this separate from the FIX
 * message types is the point of the seam: the gateway (and any real broker REST
 * client behind it) never sees FIX tags.
 */
public record BrokerOrder(
        String clOrdId,
        String account,
        String symbol,
        char side,
        double qty,
        char ordType,
        double price,
        char timeInForce) {
}
