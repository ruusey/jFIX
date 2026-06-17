package com.jfix.util;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.extern.slf4j.Slf4j;

/**
 * Fixed-rate loop runner — ported from the OpenRealm TimedWorkerThread. The game
 * server drives its 64Hz world tick with this; jFIX uses it for the engine's
 * message-drain tick, the heartbeat scan, and the stats logger.
 */
@Slf4j
@Data
@EqualsAndHashCode(callSuper = false)
public class TimedWorkerThread implements Runnable {
    private volatile boolean shutdown = false;
    private final Runnable runnable;
    private final double targetFps;

    public TimedWorkerThread(Runnable runnable, double targetFps) {
        this.runnable = runnable;
        this.targetFps = targetFps;
    }

    @Override
    public void run() {
        final long nsPerTick = (long) (1_000_000_000.0 / this.targetFps);
        long nextTickTime = System.nanoTime();

        while (!this.shutdown) {
            try {
                final long now = System.nanoTime();
                if (now >= nextTickTime) {
                    try {
                        this.runnable.run();
                    } catch (Exception tickEx) {
                        log.error("[TIMED] Tick threw — continuing. Reason: {}", tickEx.getMessage(), tickEx);
                    }
                    nextTickTime += nsPerTick;
                    // Fell behind: resync instead of spiral-of-death catch-up.
                    if (now - nextTickTime > nsPerTick * 3) {
                        nextTickTime = now + nsPerTick;
                    }
                } else {
                    final long sleepMs = (nextTickTime - now) / 1_000_000;
                    if (sleepMs > 0) {
                        Thread.sleep(sleepMs);
                    }
                }
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                this.shutdown = true;
            }
        }
    }
}
