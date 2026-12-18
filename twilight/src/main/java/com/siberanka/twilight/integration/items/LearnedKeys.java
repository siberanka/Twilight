/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.items;

import java.util.HashSet;
import java.util.Set;

final class LearnedKeys {
    private final int limit;
    private final Set<String> learned = new HashSet<>();
    private Set<String> known = Set.of();

    LearnedKeys(int limit) {
        this.limit = limit;
    }

    synchronized boolean add(String key) {
        if (key == null || known.contains(key) || learned.contains(key) || full()) return false;
        return learned.add(key);
    }

    synchronized boolean full() {
        return learned.size() >= limit;
    }

    synchronized void known(Set<String> keys) {
        known = Set.copyOf(keys);
    }

    synchronized boolean contains(String key) {
        return known.contains(key) || learned.contains(key);
    }

    synchronized boolean addSaved(String key) {
        if (key == null || learned.contains(key) || full()) return false;
        return learned.add(key);
    }

    synchronized boolean isKnown(String key) {
        return known.contains(key);
    }
}
