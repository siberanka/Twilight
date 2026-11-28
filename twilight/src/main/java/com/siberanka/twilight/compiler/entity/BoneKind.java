/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler.entity;

import java.util.Locale;

/**
 * What a bone name means to ModelEngine R4 and BetterModel, and what the entity converter does with it.
 *
 * <p>Sources: ModelEngine R4 wiki "Bone Behaviors" (tags: {@code h_ hi_ h[..]_ hi[..]_} head, {@code mount} driver seat,
 * {@code p_} passenger seat, {@code ih_ ir_ il_} item, {@code g_} ghost, {@code tag_} name tag, {@code l_} leash,
 * {@code seg_ segf_} segments, {@code tl_ tlf_} tails, {@code ik[..]_} IK limits, {@code jig_ jig[..]_} physics,
 * {@code b_} / {@code ob_} sub-hitboxes, {@code phead_ prarm_ plarm_ pbody_ prleg_ plleg_ limb[..]} player limbs) and
 * the BetterModel 3.4 bone tags ({@code h_ hi_}, {@code hitbox b_ ob_}, {@code p_} seat, {@code sp_} sub seat,
 * {@code tag_ mtag_ ptag_} name tags, player limb tags such as {@code pra_ pla_ ph_}).
 *
 * <ul>
 * <li>DROP (metadata only, cubes not drawn; the bone stays for pivot and hierarchy): {@code hitbox}, {@code shadow},
 *     seats ({@code mount}, {@code p_}, {@code sp_}, legacy {@code seat}), name tags, ghost and leash bones.</li>
 * <li>HEAD: {@code h_ hi_}, drawn and rotated by the look direction.</li>
 * <li>FALLBACK (display mode): item bones, player limbs, sub-hitboxes, segments, tails, IK and physics bones.</li>
 * </ul>
 * A ModelEngine {@code p_} bone is a passenger SEAT, not a player limb (player limbs are {@code phead_}, {@code prarm_}, ...,
 * {@code limb[type=..]}). A name that merely looks like a fallback prefix is treated as the behaviour: the safe direction.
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
    GHOST(Handling.DROP, null),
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
        if (n.equals("mount") || n.startsWith("mount_") || n.equals("seat") || n.startsWith("seat_")
                || n.startsWith("p_") || n.startsWith("sp_")) return MOUNT;
        if (n.startsWith("tag_") || n.startsWith("mtag_") || n.startsWith("ptag_")) return NAMETAG;
        if (n.startsWith("g_") || n.startsWith("l_")) return GHOST;
        if (n.startsWith("h_") || n.startsWith("hi_") || n.startsWith("h[") || n.startsWith("hi[")) return HEAD;
        if (n.startsWith("ih_") || n.startsWith("ir_") || n.startsWith("il_")) return ITEM;
        if (n.startsWith("phead_") || n.startsWith("prarm_") || n.startsWith("plarm_") || n.startsWith("pbody_")
                || n.startsWith("prleg_") || n.startsWith("plleg_") || n.startsWith("limb[")
                || n.startsWith("ph_") || n.startsWith("pra_") || n.startsWith("prfa_") || n.startsWith("pla_")
                || n.startsWith("plfa_") || n.startsWith("phip_") || n.startsWith("pw_") || n.startsWith("pc_")
                || n.startsWith("prl_") || n.startsWith("prfl_") || n.startsWith("pll_") || n.startsWith("plfl_")) return PLAYER_LIMB;
        if (n.startsWith("b_") || n.startsWith("ob_")) return SUBHITBOX;
        if (n.startsWith("ik[") || n.startsWith("seg_") || n.startsWith("segf_") || n.startsWith("tl_") || n.startsWith("tlf_")
                || n.startsWith("jig_") || n.startsWith("jig[")) return SEGMENT;
        return NORMAL;
    }
}
