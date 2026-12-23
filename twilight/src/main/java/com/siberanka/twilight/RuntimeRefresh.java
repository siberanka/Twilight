/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight;

import com.siberanka.twilight.geyser.RuntimeContent;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;

/**
 * One content refresh as a build waits for it. A refresh that takes too long lets the build go on with the restart
 * notice; when Geyser still publishes the content afterwards, the late callback runs.
 */
final class RuntimeRefresh {
    static final long TIMEOUT_MILLIS = 300_000;

    private final RuntimeContent content;
    private final Logger logger;
    private final long timeoutMillis;
    private volatile boolean closed;
    private volatile int running;
    private volatile int published;
    private volatile String last;

    RuntimeRefresh(RuntimeContent content, Logger logger, long timeoutMillis) {
        this.content = content;
        this.logger = logger;
        this.timeoutMillis = timeoutMillis;
    }

    void add(RuntimeContent.Part part) {
        content.add(part);
    }

    /** Whether Geyser is registering content now, also when the build no longer waits for it. */
    boolean running() {
        return running > 0;
    }

    /**
     * Asks Geyser to register the deployed content and waits (never call it on a server or Geyser thread).
     *
     * @param late runs on Geyser's thread when the content is published after the wait ended
     * @return whether Geyser published the content in time
     */
    boolean run(Runnable late) throws InterruptedException {
        if (closed) return false;
        AtomicBoolean decided = new AtomicBoolean();
        count(1);
        CompletableFuture<Void> done = content.refresh().whenComplete((ignored, failure) -> {
            count(-1);
            if (failure == null) {
                last = "ok";
            } else {
                last = "failed: " + RuntimeContent.reason(failure);
            }
            boolean waiting = decided.compareAndSet(false, true);
            if (failure == null) {
                synchronized (this) {
                    published++;
                }
                if (!waiting && !closed) late.run();
            }
        });
        try {
            try {
                done.get(timeoutMillis, TimeUnit.MILLISECONDS);
            } catch (TimeoutException slow) {
                if (decided.compareAndSet(false, true)) {
                    logger.warning("Geyser has not finished refreshing its Bedrock content after " + timeoutMillis / 1000
                            + " s; until it does, the change needs a restart.");
                    return false;
                }
                done.get(); // It completed at the last moment.
            }
            return !closed;
        } catch (ExecutionException failed) {
            logger.warning("Geyser did not refresh its Bedrock content (" + RuntimeContent.reason(failed.getCause()) + "); the change needs a restart.");
            return false;
        } catch (InterruptedException stopping) {
            decided.set(true);
            throw stopping;
        }
    }

    void close() {
        closed = true;
    }

    String status() {
        String now = running() ? "running" : last == null ? "ready" : "last refresh " + last;
        return now + (published > 0 ? ", " + published + " done" : "");
    }

    private synchronized void count(int by) {
        running += by;
    }
}
