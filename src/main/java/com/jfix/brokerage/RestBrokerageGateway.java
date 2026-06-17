package com.jfix.brokerage;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import lombok.extern.slf4j.Slf4j;

/**
 * Illustrative gateway that maps order intents onto a REST brokerage API
 * (Alpaca, IBKR Web API, Tradier, a prime-broker OMS…). This is the seam the
 * whole exercise points at: a FIX message arrives, the engine decodes it to a
 * {@link BrokerOrder}, and this class turns it into an HTTP call.
 *
 * In {@code dryRun} mode (the default) it builds and logs the request but does
 * not send — so it runs without a live account. Flip dryRun off and fill in
 * {@link #toBrokerEvents} for your broker's JSON to route real orders.
 *
 * The synchronous return here matches the demo's gateway contract. A real broker
 * acks over HTTP but reports fills asynchronously (webhook / streaming), so in
 * production you'd return just the PENDING/ACK here and feed later fills back
 * through the engine as unsolicited ExecutionReports.
 */
@Slf4j
public class RestBrokerageGateway implements BrokerageGateway {

    private final String baseUrl;
    private final String apiKey;
    private final boolean dryRun;
    private final HttpClient http;
    private final AtomicLong brokerOrderSeq = new AtomicLong();
    private final AtomicLong execSeq = new AtomicLong();

    public RestBrokerageGateway(String baseUrl, String apiKey, boolean dryRun) {
        this.baseUrl = baseUrl;
        this.apiKey = apiKey;
        this.dryRun = dryRun;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    }

    @Override
    public List<BrokerEvent> placeOrder(BrokerOrder order) {
        final String body = String.format(
                "{\"client_order_id\":\"%s\",\"symbol\":\"%s\",\"side\":\"%s\",\"qty\":%s,\"type\":\"%s\",\"limit_price\":%s,\"time_in_force\":\"%s\"}",
                order.clOrdId(), order.symbol(), sideToBroker(order.side()), order.qty(),
                ordTypeToBroker(order.ordType()), order.price(), timeInForceToBroker(order.timeInForce()));
        return send("POST", "/v2/orders", body, order.clOrdId());
    }

    @Override
    public List<BrokerEvent> cancelOrder(String origClOrdId, String clOrdId) {
        return send("DELETE", "/v2/orders/by-client-id/" + origClOrdId, null, clOrdId);
    }

    @Override
    public List<BrokerEvent> replaceOrder(String origClOrdId, BrokerOrder replacement) {
        final String body = String.format("{\"qty\":%s,\"limit_price\":%s,\"time_in_force\":\"%s\"}",
                replacement.qty(), replacement.price(), timeInForceToBroker(replacement.timeInForce()));
        return send("PATCH", "/v2/orders/by-client-id/" + origClOrdId, body, replacement.clOrdId());
    }

    @Override
    public List<BrokerEvent> queryStatus(String clOrdId) {
        return send("GET", "/v2/orders/by-client-id/" + clOrdId, null, clOrdId);
    }

    private List<BrokerEvent> send(String method, String path, String body, String clOrdId) {
        final String url = this.baseUrl + path;
        if (this.dryRun) {
            log.info("[BROKER-REST dryRun] {} {} key={} body={}", method, url, mask(this.apiKey), body);
            return List.of(ackEvent(clOrdId));
        }
        try {
            final HttpRequest.BodyPublisher publisher = body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body);
            final HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(10))
                    .header("Authorization", "Bearer " + this.apiKey)
                    .header("Content-Type", "application/json")
                    .method(method, publisher)
                    .build();
            final HttpResponse<String> response = this.http.send(request, HttpResponse.BodyHandlers.ofString());
            log.info("[BROKER-REST] {} {} -> {} {}", method, url, response.statusCode(), response.body());
            return toBrokerEvents(response);
        } catch (Exception e) {
            log.error("[BROKER-REST] {} {} failed. Reason: {}", method, url, e.getMessage());
            return List.of(BrokerEvent.builder()
                    .type(BrokerEvent.Type.REJECTED)
                    .execId(nextExecId())
                    .ordStatus('8')
                    .text("Broker call failed: " + e.getMessage())
                    .build());
        }
    }

    /** Map the broker's JSON response into BrokerEvents. Broker-specific — stubbed to an ACK. */
    private List<BrokerEvent> toBrokerEvents(HttpResponse<String> response) {
        // A real impl parses response.body() (Jackson/Gson) and emits ACK/FILL/etc.
        // based on the broker's order-status field.
        return List.of(ackEvent(null));
    }

    private BrokerEvent ackEvent(String clOrdId) {
        return BrokerEvent.builder()
                .type(BrokerEvent.Type.ACK)
                .brokerOrderId("BRK-" + this.brokerOrderSeq.incrementAndGet())
                .execId(nextExecId())
                .ordStatus('0')
                .text(clOrdId == null ? null : "Accepted " + clOrdId)
                .build();
    }

    private String nextExecId() {
        return "EXEC-" + this.execSeq.incrementAndGet();
    }

    private static String sideToBroker(char side) {
        return side == '1' ? "buy" : "sell";
    }

    private static String ordTypeToBroker(char ordType) {
        return ordType == '1' ? "market" : "limit";
    }

    private static String timeInForceToBroker(char timeInForce) {
        return switch (timeInForce) {
            case '1' -> "gtc";
            case '3' -> "ioc";
            case '4' -> "fok";
            default -> "day";
        };
    }

    private static String mask(String secret) {
        if (secret == null || secret.length() < 4) {
            return "****";
        }
        return "****" + secret.substring(secret.length() - 4);
    }
}
