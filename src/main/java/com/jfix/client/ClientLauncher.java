package com.jfix.client;

import com.jfix.server.ServerLauncher;

import lombok.extern.slf4j.Slf4j;

/**
 * Drives the demo initiator: connect, log on, fire one buy order, idle through a
 * couple of heartbeats, then log out.
 */
@Slf4j
public final class ClientLauncher {
    private static final String CLIENT_COMP_ID = "JFIX_CLIENT";
    private static final int HEART_BT_INT = 3;

    private ClientLauncher() {
    }

    public static void main(String[] args) throws Exception {
        final String host = args.length > 0 ? args[0] : "127.0.0.1";
        final int port = args.length > 1 ? Integer.parseInt(args[1]) : ServerLauncher.DEFAULT_PORT;

        final FixInitiator initiator =
                new FixInitiator(host, port, CLIENT_COMP_ID, ServerLauncher.SERVER_COMP_ID, HEART_BT_INT);
        initiator.connect();

        waitForLogon(initiator);
        initiator.sendOrder("CLORD-1", "AAPL", '1', 100, 99.5);

        // Idle long enough for at least one heartbeat exchange in each direction.
        Thread.sleep(8000);

        initiator.logout();
        Thread.sleep(500);
        initiator.close();
        log.info("[CLIENT] Demo complete");
    }

    private static void waitForLogon(FixInitiator initiator) throws InterruptedException {
        final long deadline = System.currentTimeMillis() + 5000;
        while (!initiator.isLoggedOn() && System.currentTimeMillis() < deadline) {
            Thread.sleep(50);
        }
        if (!initiator.isLoggedOn()) {
            throw new IllegalStateException("Logon was not acknowledged within 5s");
        }
    }
}
