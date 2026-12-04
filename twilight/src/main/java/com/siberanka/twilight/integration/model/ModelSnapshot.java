/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import java.util.List;

/**
 * The state of one model on the server, whatever provider keeps it (ModelEngine, BetterModel): what a Bedrock
 * entity needs to show it. Providers fill this through their public API (reflection, version tolerant).
 */
public interface ModelSnapshot {
    /** {@code modelengine} or {@code bettermodel}. */
    String provider();

    /** The model id: the source file name without extension, lower case. */
    String key();

    /** Model scale (1 = as modelled). */
    float scale();

    /** Hitbox size in blocks (0: unknown, keep the entity's own). */
    float hitboxWidth();

    float hitboxHeight();

    /** Whether the bone is shown right now; null when the provider does not know the bone (the blueprint flag counts). */
    Boolean visible(String boneId);

    /** The bone tint as 0xRRGGBB, or -1 for none (white and unset are none). */
    int tint(String boneId);

    /** Damage flash on. */
    boolean hurt();

    /** Names of the animations playing now, after override and state-machine layer resolution. */
    List<String> animations();

    /** Head yaw and pitch relative to the body, in degrees. */
    float headYaw();

    float headPitch();

    /** Body yaw in degrees (the way the model faces). */
    float bodyYaw();

    /**
     * The yaw the carrier entity has on the Java side, in degrees. Geyser turns the Bedrock actor with it, so the model's own
     * rotation is the body yaw minus this (a carrier that never rotates, like ModelEngine's hitbox entity, answers 0).
     */
    default float carrierYaw() { return 0f; }

    /**
     * The entity Geyser sees for this model on the Java side (ModelEngine sends no base entity; its hitbox entity stands for
     * the model), or null while it does not exist yet.
     */
    java.util.UUID carrierUuid();

    int carrierId();

    /** Exact identities of the ModelEngine display and hitbox pivots, if present. */
    default List<ModelWire.Target> pivots() { return List.of(); }

    /** Java entity ids of the model's bone displays (exact link for hiding them); empty when unknown. */
    java.util.Set<Integer> boneIds();

    /** Why this model cannot be shown as an entity right now (changepart, manual animator, several models...), or null. */
    String unsupported();
}
