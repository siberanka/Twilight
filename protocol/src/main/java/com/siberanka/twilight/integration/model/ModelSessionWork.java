/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** One immediate drain and one delayed visibility retry per viewer. */
final class ModelSessionWork<K> {
    record Batch<K>(Set<K> dirty, Set<K> restores, boolean reap, boolean refresh) {
        void visitFrames(Consumer<K> keyed, Runnable scan) {
            if (refresh) scan.run();
            else dirty.forEach(keyed);
        }
    }

    private final Consumer<Runnable> execute, scheduleRetry;
    private final Consumer<Batch<K>> reconcile;
    private final Runnable retry;
    private Set<K> dirty = new LinkedHashSet<>(), restores = new LinkedHashSet<>();
    private boolean scheduled, retryScheduled, reap, refresh, closed;

    ModelSessionWork(Consumer<Runnable> execute, Consumer<Runnable> scheduleRetry, Consumer<Batch<K>> reconcile, Runnable retry) {
        this.execute = execute;
        this.scheduleRetry = scheduleRetry;
        this.reconcile = reconcile;
        this.retry = retry;
    }

    synchronized void frame(K key) {
        if (closed) return;
        dirty.add(key);
        arm();
    }

    synchronized void discardFrame(K key) { dirty.remove(key); }

    synchronized void discardFrames(Predicate<K> select) { dirty.removeIf(select); }

    synchronized void restore(K key) {
        if (closed) return;
        restores.add(key);
        arm();
    }

    synchronized void discardRestore(K key) { restores.remove(key); }

    synchronized void reap() {
        if (closed) return;
        reap = true;
        arm();
    }

    synchronized void refresh() {
        if (closed) return;
        refresh = true;
        reap = true;
        arm();
    }

    private void arm() {
        if (scheduled) return;
        scheduled = true;
        try {
            execute.accept(this::drain);
        } catch (RejectedExecutionException closing) {
            scheduled = false;
        }
    }

    private void drain() {
        Batch<K> batch;
        synchronized (this) {
            if (closed) return;
            batch = new Batch<>(dirty, restores, reap, refresh);
            dirty = new LinkedHashSet<>();
            restores = new LinkedHashSet<>();
            reap = false;
            refresh = false;
        }
        try {
            reconcile.accept(batch);
        } finally {
            synchronized (this) {
                scheduled = false;
                if (!closed && (reap || !dirty.isEmpty() || !restores.isEmpty())) arm();
            }
        }
    }

    synchronized void scheduleRetry() {
        if (closed || retryScheduled) return;
        retryScheduled = true;
        try {
            scheduleRetry.accept(this::runRetry);
        } catch (RejectedExecutionException closing) {
            retryScheduled = false;
        }
    }

    private void runRetry() {
        synchronized (this) {
            if (closed) return;
            retryScheduled = false;
        }
        retry.run();
    }

    synchronized void close() {
        closed = true;
        dirty.clear();
        restores.clear();
    }
}
