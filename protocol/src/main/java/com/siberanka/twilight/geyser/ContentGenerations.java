/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.geyser;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * What one Twilight part registered with Geyser, per content generation. Geyser normally registers custom content once,
 * when it starts. A Geyser that can refresh it asks again while players are online, and may still reject the result, so
 * a later registration is only a candidate until it is published. A session keeps the generation it started with.
 *
 * @param <T> an immutable description of the registered content
 */
public final class ContentGenerations<T> implements RuntimeContent.Part {
    private final Map<Object, T> sessions = Collections.synchronizedMap(new WeakHashMap<>());
    private final T none;
    private volatile T active;
    private T candidate;
    private boolean defined;

    public ContentGenerations(T none) {
        this.none = none;
        this.active = none;
    }

    /** Takes what was just registered: at once the first time, afterwards as the candidate of a refresh. */
    public synchronized void define(T content) {
        if (defined) {
            candidate = content;
        } else {
            defined = true;
            active = content;
        }
    }

    /** The published content, for new sessions. */
    public T active() {
        return active;
    }

    /** Pins a session that starts now. Call it when the session is created, before it logs in. */
    public void pin(Object session) {
        if (session != null) sessions.putIfAbsent(session, active);
    }

    /**
     * The content a session may use. A session that was created before a refresh and logged in after it is treated as
     * an old one: callers also check the pack it was offered, so it only uses what both generations have.
     */
    public T of(Object session) {
        T pinned = session == null ? null : sessions.get(session);
        return pinned == null ? active : pinned;
    }

    public void forget(Object session) {
        if (session != null) sessions.remove(session);
    }

    @Override public synchronized void commit() {
        if (candidate == null) return;
        active = candidate;
        candidate = null;
    }

    @Override public synchronized void rollback() {
        candidate = null;
    }

    public synchronized void clear() {
        sessions.clear();
        candidate = null;
        active = none;
    }
}
