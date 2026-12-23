/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.proxy;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Collects content changes and asks Geyser for one refresh after a quiet time. Every change comes with what Twilight does
 * when only a restart helps; that runs when the refresh fails or takes too long. Callbacks run without this object's lock.
 */
final class ContentRefresh implements AutoCloseable {
    static final long QUIET_MILLIS = 3_000, TIMEOUT_MILLIS = 300_000;

    private final BiConsumer<Runnable, Long> later;
    private final Supplier<CompletableFuture<Void>> refresh;
    private final Consumer<Set<String>> onSuccess;
    private final Consumer<Throwable> onFailure;
    private final Map<String, Runnable> waiting = new LinkedHashMap<>();
    private long timer;
    private Attempt running;
    private boolean closed;
    private String last;

    ContentRefresh(BiConsumer<Runnable, Long> later, Supplier<CompletableFuture<Void>> refresh,
                   Consumer<Set<String>> onSuccess, Consumer<Throwable> onFailure) {
        this.later = later;
        this.refresh = refresh;
        this.onSuccess = onSuccess;
        this.onFailure = onFailure;
    }

    /** A change that Geyser must register; {@code restart} is what happens without a refresh. */
    void request(String reason, Runnable restart) {
        long version;
        boolean hangs;
        synchronized (this) {
            if (closed) return;
            waiting.put(reason, restart);
            version = ++timer;
            hangs = running != null && running.timedOut;
        }
        // Geyser may never answer the refresh before this one: say now what a restart would do.
        if (hangs) restart.run();
        later.accept(() -> start(version), QUIET_MILLIS);
    }

    /** A change made while Geyser is about to read it: part of the running refresh, or false when there is none. */
    boolean joined(String reason, Runnable restart) {
        boolean slow;
        synchronized (this) {
            if (closed || running == null) return false;
            running.changes.put(reason, restart);
            slow = running.timedOut;
        }
        if (slow) restart.run(); // The admins were told already; a success still clears it.
        return true;
    }

    private void start(long version) {
        Attempt attempt;
        synchronized (this) {
            if (closed || running != null || version != timer || waiting.isEmpty()) return;
            attempt = new Attempt(new LinkedHashMap<>(waiting));
            waiting.clear();
            running = attempt;
        }
        later.accept(() -> timeout(attempt), TIMEOUT_MILLIS);
        CompletableFuture<Void> future;
        try {
            future = refresh.get();
            if (future == null) throw new IllegalStateException("Geyser returned no result");
        } catch (RuntimeException | LinkageError failure) {
            finish(attempt, failure);
            return;
        }
        future.whenComplete((ignored, failure) -> finish(attempt, failure));
    }

    private void timeout(Attempt attempt) {
        List<Runnable> restarts;
        synchronized (this) {
            if (closed || running != attempt) return;
            attempt.timedOut = true;
            restarts = List.copyOf(attempt.changes.values());
        }
        onFailure.accept(new java.util.concurrent.TimeoutException("no answer after " + TIMEOUT_MILLIS / 1000 + " s"));
        restarts.forEach(Runnable::run);
    }

    private void finish(Attempt attempt, Throwable problem) {
        Throwable failure = problem == null ? null : com.siberanka.twilight.geyser.RuntimeContent.cause(problem);
        boolean again;
        long version;
        synchronized (this) {
            if (closed || running != attempt) return;
            running = null;
            last = failure == null ? "ok" : "failed (" + com.siberanka.twilight.geyser.RuntimeContent.reason(failure) + ")";
            again = !waiting.isEmpty();
            version = again ? ++timer : timer;
        }
        if (failure == null) {
            onSuccess.accept(Set.copyOf(attempt.changes.keySet()));
        } else if (!attempt.timedOut) {
            onFailure.accept(failure);
            attempt.changes.values().forEach(Runnable::run);
        }
        if (again) later.accept(() -> start(version), QUIET_MILLIS);
    }

    synchronized boolean running() {
        return running != null;
    }

    /** Whether a refresh runs or is about to. */
    synchronized boolean busy() {
        return !closed && (running != null || !waiting.isEmpty());
    }

    synchronized String status() {
        return running != null ? "running" : last == null ? "ready" : "last " + last;
    }

    @Override public synchronized void close() {
        closed = true;
        waiting.clear();
    }

    private static final class Attempt {
        private final Map<String, Runnable> changes;
        private volatile boolean timedOut;

        private Attempt(Map<String, Runnable> changes) {
            this.changes = changes;
        }
    }
}
