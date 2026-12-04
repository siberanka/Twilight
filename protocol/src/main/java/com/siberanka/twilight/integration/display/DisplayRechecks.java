/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.display;

import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** Coalesces pending display reconciliations while a viewer's event loop catches up. */
final class DisplayRechecks<S> {
    private final ConcurrentHashMap<S, Object> pending = new ConcurrentHashMap<>();

    void submit(S session, Consumer<Runnable> schedule, Runnable reconcile) {
        Object ticket = new Object();
        if (pending.putIfAbsent(session, ticket) != null) return;
        try {
            schedule.accept(() -> {
                if (pending.remove(session, ticket)) reconcile.run();
            });
        } catch (RuntimeException failure) {
            pending.remove(session, ticket);
            throw failure;
        }
    }

    void remove(S session) { pending.remove(session); }

    void clear() { pending.clear(); }
}
