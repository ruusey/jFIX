package com.jfix.client;

import java.net.URI;

import com.jfix.server.ServerLauncher;

import lombok.extern.slf4j.Slf4j;

/**
 * Runs the demo initiator over the WebSocket bridge: connect, log on, fire one
 * buy order, idle through a couple of heartbeats, then log out. Point it at the
 * acceptor's WebSocket port (TCP port + 1, default 9877).
 *
 * Usage: WebSocketClientLauncher [host] [wsPort]
 */
@Slf4j
public final class WebSocketClientLauncher {
    private static final String CLIENT_COMP_ID = "JFIX_WS_CLIENT";
    private static final int HEART_BT_INT = 3;

    private WebSocketClientLauncher() {
    }

    public static void main(String[] args) throws Exception {
        final String host = args.length > 0 ? args[0] : "127.0.0.1";
        final int wsPort = args.length > 1 ? Integer.parseInt(args[1]) : ServerLauncher.DEFAULT_PORT + 1;
        final URI uri = URI.create("ws://" + host + ":" + wsPort);

        final FixWebSocketInitiator initiator =
                new FixWebSocketInitiator(uri, CLIENT_COMP_ID, ServerLauncher.SERVER_COMP_ID, HEART_BT_INT);

        if (!initiator.connectBlocking()) {
            throw new IllegalStateException("Could not connect to " + uri);
        }
        waitForLogon(initiator);
        initiator.sendOrder("WSCLORD-1", "MSFT", '1', 50, 410.25);

        // Idle long enough for at least one heartbeat exchange in each direction.
        Thread.sleep(8000);

        initiator.logout();
        Thread.sleep(500);
        initiator.closeBlocking();
        log.info("[WS-CLIENT] Demo complete");
    }

    private static void waitForLogon(FixWebSocketInitiator initiator) throws InterruptedException {
        final long deadline = System.currentTimeMillis() + 5000;
        while (!initiator.isLoggedOn() && System.currentTimeMillis() < deadline) {
            Thread.sleep(50);
        }
        if (!initiator.isLoggedOn()) {
            throw new IllegalStateException("Logon was not acknowledged within 5s");
        }
    }
}
