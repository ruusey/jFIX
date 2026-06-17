package com.jfix.util;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicInteger;

import lombok.extern.slf4j.Slf4j;

/**
 * Shared daemon thread pool and fork helpers — ported from the OpenRealm
 * WorkerThread, trimmed to the API the network layer actually uses
 * ({@link #submitAndForkRun}, {@link #runLater}). The game server splits this
 * into three pools (general / blocking-IO / CPU-tick); jFIX has no data-service
 * IO storms to isolate, so a single pool is enough.
 */
@Slf4j
public final class WorkerThread {
    private static final int POOL_COUNT = Math.max(4, Runtime.getRuntime().availableProcessors() * 4);

    private static final ThreadPoolExecutor EXECUTOR =
            (ThreadPoolExecutor) Executors.newFixedThreadPool(POOL_COUNT, namedFactory("jfix-worker"));

    private WorkerThread() {
    }

    private static ThreadFactory namedFactory(String prefix) {
        final AtomicInteger counter = new AtomicInteger(0);
        return runnable -> {
            final Thread thread = new Thread(runnable);
            thread.setName(prefix + "-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
    }

    public static CompletableFuture<?> submit(Runnable runnable) {
        if (runnable == null) {
            return CompletableFuture.completedFuture(null);
        }
        return CompletableFuture.runAsync(runnable, EXECUTOR);
    }

    /** Submit long-running loops (selector write thread, reaper, fixed-rate ticks). */
    public static CompletableFuture<?>[] submitAndForkRun(Runnable... runnables) {
        if (runnables == null) {
            return new CompletableFuture[0];
        }
        final CompletableFuture<?>[] futures = new CompletableFuture[runnables.length];
        for (int i = 0; i < runnables.length; i++) {
            futures[i] = submit(runnables[i]);
        }
        return futures;
    }

    public static void runLater(Runnable runnable, long delayMillis) {
        submit(() -> {
            try {
                Thread.sleep(delayMillis);
                runnable.run();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                log.error("[WORKER] Deferred task failed. Reason: {}", e.getMessage());
            }
        });
    }
}
