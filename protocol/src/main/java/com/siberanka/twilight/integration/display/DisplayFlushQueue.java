/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.display;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * Spreads the Bedrock updates of one session's displays over its ticks.
 *
 * <p>Every ModelEngine or BetterModel bone is a display, about 25 per model, and each one moves several times a
 * second. Geyser translates those updates on the session's thread; a crowd of models used to keep that thread busy
 * for longer than a tick, so its client ticks went out in bursts and the server's packet limiter kicked the player.
 * The queue keeps that work bounded:
 * <ul>
 *   <li>a display whose state changed is flushed at once while the tick's budget lasts, else it waits (updates that
 *       arrive meanwhile merge into the one pending flush);</li>
 *   <li>far displays are flushed less often (every 2nd, 4th or 8th tick), near ones every tick;</li>
 *   <li>what the budget cannot carry waits for a later tick, nearest displays first, then the longest waiting.</li>
 * </ul>
 * The caller sends the pose with an interpolation as long as the gap since the previous flush (the lag it gets), so
 * motion stays continuous. A queue belongs to one session thread and is not synchronised.
 */
final class DisplayFlushQueue {
    /** Squared distances (blocks) that end the near tiers: flush every tick up to 16 blocks, every 2nd to 32, every 4th to 64, else every 8th. */
    private static final double[] TIER_LIMITS = {16 * 16, 32 * 32, 64 * 64};
    private static final int[] TIER_TICKS = {1, 2, 4, 8};
    static final int MAX_LAG = 8;

    /** What a queue flushes. */
    interface Target {
        /** Whether the target still exists (a despawned display is dropped from the queue). */
        boolean alive();

        /** Sends the pending state; {@code lagTicks} is the gap since the previous flush (1 when it is up to date). Returns whether anything was sent. */
        boolean flush(int lagTicks);
    }

    /** The queue state of one target. */
    static final class Slot {
        private final Target target;
        private boolean queued;
        private long lastFlush = Long.MIN_VALUE / 2;
        private long waitingSince;
        private double distanceSquared;

        Slot(Target target) { this.target = target; }
    }

    /** Runs a task after a delay on the session's thread. */
    @FunctionalInterface
    interface Scheduler {
        void after(Runnable task, long millis);
    }

    private final int budget;
    private final Scheduler scheduler;
    private final LongSupplier ticks;
    private final Runnable idle;
    private List<Slot> pending = new ArrayList<>(), spare = new ArrayList<>(), candidates = new ArrayList<>();
    private boolean drainScheduled;
    private long spentAt = Long.MIN_VALUE;
    private int spent;
    private long flushes, deferred;

    /**
     * @param budget flushes per tick
     * @param ticks  the current tick number (50 ms steps)
     * @param idle   called when a drain leaves nothing pending, so the owner can forget an unused queue
     */
    DisplayFlushQueue(int budget, Scheduler scheduler, LongSupplier ticks, Runnable idle) {
        this.budget = Math.max(1, budget);
        this.scheduler = scheduler;
        this.ticks = ticks;
        this.idle = idle;
    }

    static int interval(double distanceSquared) {
        for (int i = 0; i < TIER_LIMITS.length; i++) if (distanceSquared <= TIER_LIMITS[i]) return TIER_TICKS[i];
        return TIER_TICKS[TIER_TICKS.length - 1];
    }

    private static int tier(double distanceSquared) {
        for (int i = 0; i < TIER_LIMITS.length; i++) if (distanceSquared <= TIER_LIMITS[i]) return i;
        return TIER_LIMITS.length;
    }

    /** A target has something to send. Flushes it now when its tier and the tick's budget allow, else queues it (once). */
    void mark(Slot slot, double distanceSquared) {
        slot.distanceSquared = distanceSquared;
        if (slot.queued) return;
        long tick = ticks.getAsLong();
        refill(tick);
        if (pending.isEmpty() && spent < budget && slot.lastFlush + interval(distanceSquared) <= tick) {
            send(slot, tick);
            return;
        }
        enqueue(slot, tick);
    }

    private void enqueue(Slot slot, long tick) {
        slot.queued = true;
        slot.waitingSince = tick;
        deferred++;
        pending.add(slot);
        if (!drainScheduled) {
            drainScheduled = true;
            scheduler.after(this::drain, 50);
        }
    }

    private void refill(long tick) {
        if (tick != spentAt) {
            spentAt = tick;
            spent = 0;
        }
    }

    private void send(Slot slot, long tick) {
        int lag = (int) Math.clamp(tick - slot.lastFlush, 1, MAX_LAG);
        if (slot.target.flush(lag)) {
            slot.lastFlush = tick;
            spent++;
            flushes++;
        }
    }

    /** Flushes the waiting targets that are due, nearest first, as far as the tick's budget goes. */
    void drain() {
        drainScheduled = false;
        long tick = ticks.getAsLong();
        refill(tick);
        candidates.clear();
        spare.clear();
        for (Slot slot : pending) {
            if (!slot.target.alive()) {
                slot.queued = false;
            } else if (slot.lastFlush + interval(slot.distanceSquared) <= tick) {
                candidates.add(slot);
            } else {
                spare.add(slot);
            }
        }
        int room = Math.max(0, budget - spent);
        if (candidates.size() > room) {
            candidates.sort(Comparator.<Slot>comparingInt(slot -> tick - slot.waitingSince >= MAX_LAG ? -1 : tier(slot.distanceSquared)).thenComparingLong(slot -> slot.waitingSince));
            spare.addAll(candidates.subList(room, candidates.size()));
            candidates.subList(room, candidates.size()).clear();
        }
        for (Slot slot : candidates) {
            slot.queued = false;
            send(slot, tick);
            // A flush that sent nothing (state already current) leaves nothing to wait for.
        }
        List<Slot> swap = pending;
        pending = spare;
        spare = swap;
        spare.clear();
        candidates.clear();
        if (pending.isEmpty()) {
            idle.run();
        } else {
            drainScheduled = true;
            scheduler.after(this::drain, 50);
        }
    }

    int pending() { return pending.size(); }
    long flushes() { return flushes; }
    long deferred() { return deferred; }
}
