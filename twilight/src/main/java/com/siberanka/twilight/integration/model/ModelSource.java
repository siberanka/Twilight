/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import org.bukkit.entity.Entity;

import java.util.function.Consumer;

/** A model plugin that keeps models on server entities (ModelEngine, BetterModel). */
public interface ModelSource {
    String provider();

    /** Whether the plugin is installed and its API could be reached. */
    boolean available();

    /** The model on this entity right now (a copy of its state), or null when it has none. */
    ModelSnapshot snapshot(Entity entity);

    /** Reports entities that gain or lose a model, on the server thread. */
    void listen(org.bukkit.plugin.Plugin owner, Consumer<Entity> added, Consumer<Entity> removed);
}
