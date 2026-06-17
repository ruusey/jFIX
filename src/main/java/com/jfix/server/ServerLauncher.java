package com.jfix.server;

import lombok.extern.slf4j.Slf4j;

/**
 * Boots the FIX acceptor: NIO transport + engine (dispatch, sequencing,
 * heartbeats, stats) plus the WebSocket bridge. Analogous to OpenRealm's
 * ServerLauncher, which starts the NioServer and the WebSocketGameServer side by
 * side over the same packet pipeline.
 */
@Slf4j
public final class ServerLauncher {
    public static final int DEFAULT_PORT = 9876;
    public static final String SERVER_COMP_ID = "JFIX_SERVER";

    private ServerLauncher() {
    }

    public static void main(String[] args) {
        final int port = args.length > 0 ? Integer.parseInt(args[0]) : DEFAULT_PORT;
        final int webSocketPort = port + 1;

        final FixNioServer server = new FixNioServer(port, SERVER_COMP_ID);
        final FixEngine engine = new FixEngine(server);
        engine.start();

        final Thread acceptThread = new Thread(server, "fix-accept");
        acceptThread.start();

        final FixWebSocketServer webSocketServer = new FixWebSocketServer(webSocketPort, server);
        webSocketServer.start();

        log.info("[FIX] {} ready — TCP {} / WebSocket {}. Run com.jfix.client.ClientLauncher to connect.",
                SERVER_COMP_ID, port, webSocketPort);

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            engine.shutdown();
            server.shutdown();
            try {
                webSocketServer.stop();
            } catch (Exception ignored) {
                // shutdown best-effort
            }
        }));
    }
}
