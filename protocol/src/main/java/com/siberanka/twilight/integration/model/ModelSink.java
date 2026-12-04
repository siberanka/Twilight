/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import java.util.Set;
import java.util.UUID;

/**
 * Where the server side of entity render mode sends what it reads from ModelEngine and BetterModel: the Geyser on the same
 * server ({@link EntityModelBridge}), or twilight-proxy over the signed channel when Geyser runs on the proxy. All calls come
 * from the server thread.
 */
public interface ModelSink {
    /** The models this server's pack offers as entities. */
    EntityModelCatalog catalog();

    /** Whether Bedrock viewers can be shown this model as an entity right now (otherwise it stays in display mode). */
    boolean has(String modelId);

    void mark(UUID uuid, String modelId, String provider, String key, ModelFrame frame);

    default void mark(UUID uuid, String modelId, String provider, String key, ModelFrame frame, ModelWire.Target target) {
        mark(uuid, modelId, provider, key, frame);
    }

    default void mark(UUID uuid, String modelId, String provider, String key, ModelFrame frame,
                      ModelWire.Target target, java.util.List<ModelWire.Target> pivots) {
        mark(uuid, modelId, provider, key, frame, target);
    }

    void unmark(UUID uuid, int javaId);

    void forget(UUID uuid);

    void bones(UUID uuid, Set<Integer> ids);

    void update(int javaId, UUID uuid, ModelFrame frame, boolean full);

    void reveal(UUID uuid);

    /** Called every other tick on the server thread: sinks that batch send what is pending. */
    default void flush() {}

    /** Diagnostics: Bedrock entities alive, spawns since start, spawn statistics, bone displays hidden. */
    int liveEntities();

    int spawns();

    String spawnStats();

    int removedDisplays();
}
