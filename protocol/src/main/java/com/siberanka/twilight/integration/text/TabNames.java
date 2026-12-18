/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.text;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Holds the Bedrock player-list names recorded for a session. */
public final class TabNames {
    private final Map<UUID, String> names = new HashMap<>();

    /** Records a name, or removes it when the value is null or empty. */
    public synchronized void put(UUID uuid, String name) {
        if (name == null || name.isEmpty()) {
            names.remove(uuid);
        } else if (names.containsKey(uuid) || names.size() < 4096) {
            names.put(uuid, name);
        }
    }

    /** Removes a recorded name. */
    /** Sets the name like {@link #put} and reports whether the stored value changed. */
    public synchronized boolean change(UUID uuid, String name) {
        String previous = get(uuid);
        put(uuid, name);
        return !java.util.Objects.equals(previous, get(uuid));
    }

    public synchronized void remove(UUID uuid) {
        names.remove(uuid);
    }

    /** Returns the recorded name, or null. */
    public synchronized String get(UUID uuid) {
        return names.get(uuid);
    }

    /** Removes all recorded names. */
    public synchronized void clear() {
        names.clear();
    }

    /** Returns the number of recorded names. */
    public synchronized int size() {
        return names.size();
    }
}
