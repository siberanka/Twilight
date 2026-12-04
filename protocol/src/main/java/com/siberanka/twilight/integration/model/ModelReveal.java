/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import java.util.concurrent.TimeUnit;

/** Keeps only the latest visibility refresh and collapses elapsed retries after a stalled loop. */
final class ModelReveal {
    private static final long[] DELAYS = {50, 150, 400, 1000, 2500};
    private record Request(long start, int attempts) {}

    private volatile Request request;
    private Request processing;
    private int next;

    void request(long now, boolean spawn) {
        int attempts = spawn ? DELAYS.length : DELAYS.length - 1;
        request = new Request(now, attempts);
    }

    boolean retry(long now, Runnable reveal) {
        Request latest = request;
        if (latest == null) return false;
        boolean fresh = processing != latest;
        if (fresh) {
            processing = latest;
            next = 0;
        }
        int previous = next;
        long elapsed = TimeUnit.NANOSECONDS.toMillis(now - latest.start());
        while (next < latest.attempts() && elapsed >= DELAYS[next]) next++;
        if (fresh || next != previous) reveal.run();
        return next < latest.attempts();
    }
}
