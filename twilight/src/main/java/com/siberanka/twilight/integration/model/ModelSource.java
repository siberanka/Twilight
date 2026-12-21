/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import org.bukkit.entity.Entity;

import java.util.function.Consumer;

/** A model plugin that keeps models on server entities (ModelEngine, BetterModel). */
public interface ModelSource {
    String provider();

    /** Whether the plugin is installed and its API could be reached. */
    boolean available();

    /** The model plugin version (diagnostics), or "-" when unknown. */
    default String version() { return "-"; }

    /** Why the API is unavailable, or "ok" when it was reached (diagnostics). */
    default String apiStatus() { return available() ? "ok" : "API not reachable"; }

    /** The model on this entity right now (a copy of its state), or null when it has none. */
    ModelSnapshot snapshot(Entity entity);

    /**
     * Sends the model's entities to one viewer again (its bone displays are not created for viewers that see the model as one
     * entity, so a model that falls back to display mode needs them). A source that cannot do it does nothing.
     */
    default void resend(Entity entity, java.util.UUID viewer) {}

    default void unlisten() {}

    /** Reports entities that gain or lose a model, on the server thread. */
    void listen(org.bukkit.plugin.Plugin owner, Consumer<Entity> added, Consumer<Entity> removed);
}
