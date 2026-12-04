/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.display;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

/** Coalesces pending display reconciliations while a viewer's event loop catches up. */
final class DisplayRechecks<S> {
    private final Map<S, Object> pending = new HashMap<>();
    private final Set<S> disconnected = Collections.newSetFromMap(new WeakHashMap<>());
    private boolean closed;

    synchronized void submit(S session, Consumer<Runnable> schedule, Runnable reconcile) {
        if (stopped(session)) return;
        Object ticket = new Object();
        if (pending.putIfAbsent(session, ticket) != null) return;
        try {
            schedule.accept(() -> {
                if (take(session, ticket)) reconcile.run();
            });
        } catch (RejectedExecutionException closing) {
            pending.remove(session, ticket);
        }
    }

    private synchronized boolean take(S session, Object ticket) {
        return pending.remove(session, ticket);
    }

    synchronized boolean stopped(S session) { return closed || disconnected.contains(session); }

    synchronized void remove(S session) {
        disconnected.add(session);
        pending.remove(session);
    }

    synchronized void clear() {
        closed = true;
        pending.clear();
    }
}
