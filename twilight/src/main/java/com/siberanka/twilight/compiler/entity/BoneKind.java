/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler.entity;

import java.util.Locale;

/**
 * What a bone name means to ModelEngine and BetterModel, and what the entity converter does with it.
 *
 * <p>Table (name rule, handling):
 * <ul>
 * <li>{@code hitbox}, {@code shadow}, {@code mount}/{@code seat}, {@code tag_*}: DROP. The bone stays in the geometry for
 *     its pivot and hierarchy but its cubes are not drawn; the runtime reads the hitbox, shadow, seat and name-tag
 *     positions from the manifest.</li>
 * <li>{@code h_*}, {@code hi_*}: HEAD (BetterModel and ModelEngine head bones): drawn, rotated by the look direction.</li>
 * <li>{@code i_*} item bones, {@code p_*} player limbs, {@code g_*} ghost bones, {@code b_*} / {@code ob_*} sub-hitboxes,
 *     {@code ik_*} / {@code sg_*} / {@code seg_*} IK and segment bones: FALLBACK. The model stays in display mode.</li>
 * </ul>
 * The prefixes follow the providers' documentation as far as it is known; a name that merely looks like one (a normal bone
 * called {@code b_arm}) is treated as the behaviour, which falls back to display mode: always the safe direction.
 */
public enum BoneKind {
    NORMAL(Handling.RENDER, null),
    HEAD(Handling.RENDER, null),
    HITBOX(Handling.DROP, null),
    SHADOW(Handling.DROP, null),
    MOUNT(Handling.DROP, null),
    NAMETAG(Handling.DROP, null),
    ITEM(Handling.FALLBACK, "bone-item"),
    PLAYER_LIMB(Handling.FALLBACK, "bone-player-limb"),
    GHOST(Handling.FALLBACK, "bone-ghost"),
    SUBHITBOX(Handling.FALLBACK, "bone-subhitbox"),
    SEGMENT(Handling.FALLBACK, "bone-ik-segment");

    public enum Handling { RENDER, DROP, FALLBACK }

    public final Handling handling;
    public final String reason;

    BoneKind(Handling handling, String reason) {
        this.handling = handling;
        this.reason = reason;
    }

    public static BoneKind of(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        if (n.equals("hitbox")) return HITBOX;
        if (n.equals("shadow")) return SHADOW;
        if (n.equals("mount") || n.startsWith("mount_") || n.equals("seat") || n.startsWith("seat_")) return MOUNT;
        if (n.startsWith("tag_")) return NAMETAG;
        if (n.startsWith("h_") || n.startsWith("hi_")) return HEAD;
        if (n.startsWith("i_")) return ITEM;
        if (n.startsWith("p_")) return PLAYER_LIMB;
        if (n.startsWith("g_")) return GHOST;
        if (n.startsWith("b_") || n.startsWith("ob_")) return SUBHITBOX;
        if (n.startsWith("ik_") || n.equals("ik") || n.startsWith("sg_") || n.startsWith("seg_")) return SEGMENT;
        return NORMAL;
    }
}
