/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import java.util.Set;

/** Decides whether a display entity is a bone display of an entity-mode model: by the ids the model plugin reports, never by distance. */
public final class BoneLinks {
    private BoneLinks() {}

    public static boolean linked(Iterable<Set<Integer>> boneSetsOfLiveModels, int displayJavaId) {
        for (Set<Integer> ids : boneSetsOfLiveModels) if (ids.contains(displayJavaId)) return true;
        return false;
    }
}
