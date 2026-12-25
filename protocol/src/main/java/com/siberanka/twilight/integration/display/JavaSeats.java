/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.display;

import org.cloudburstmc.math.vector.Vector3f;

import java.util.Map;
import java.util.Set;

/**
 * Where Java puts an item display that rides a mob, relative to the mob's feet. Plugins such as BetterModel subtract exactly this
 * point from their bone positions, so another height moves the whole model: Geyser's general rule (three quarters of the mob's
 * height) drew a model on a zombie 0.55 block too low.
 */
public final class JavaSeats {
    /**
     * Mobs whose passenger point is not the top of the hitbox Geyser gives them: Java's own points (measured on Paper
     * 1.21.4 and 26.4, adult, scale 1), and the hitbox tops of the mobs Geyser makes 1.8 blocks high.
     */
    private static final Map<String, Vector3f> SEATS = Map.ofEntries(
            seat("CAT", 0.5125f, 0f),
            seat("CHICKEN", 0.7f, -0.1f),
            seat("COW", 1.36875f, 0f),
            seat("DONKEY", 1.1125f, 0f),
            seat("DROWNED", 2.0125f, 0f),
            seat("ELDER_GUARDIAN", 2.35063f, 0f),
            seat("ENDERMAN", 2.80625f, 0f),
            seat("ENDERMITE", 0.2375f, 0f),
            seat("EVOKER", 2f, 0f),
            seat("FOX", 0.6375f, -0.25f),
            seat("FROG", 0.375f, -0.25f),
            seat("FROSTBITE", 2.0125f, 0f),
            seat("GHAST", 4.0625f, 0f),
            seat("GOAT", 1.1125f, 0f),
            seat("GUARDIAN", 0.975f, 0f),
            seat("HOGLIN", 1.49375f, 0f),
            seat("HORSE", 1.44375f, 0f),
            seat("HUSK", 2.075f, 0f),
            seat("ILLUSIONER", 2f, 0f),
            seat("LLAMA", 1.37f, -0.3f),
            seat("MOOSHROOM", 1.36875f, 0f),
            seat("MULE", 1.2125f, 0f),
            seat("NAUTILUS", 1.1375f, 0f),
            seat("OCELOT", 0.6375f, 0f),
            seat("PARROT", 0.4625f, 0f),
            seat("PARCHED", 1.99f, 0f),
            seat("PHANTOM", 0.3375f, 0f),
            seat("PIG", 0.86875f, 0f),
            seat("PIGLIN", 2.0125f, 0f),
            seat("PIGLIN_BRUTE", 2.0125f, 0f),
            seat("PILLAGER", 2f, 0f),
            seat("RAVAGER", 2.2625f, -0.0625f),
            seat("SHEEP", 1.2375f, 0f),
            seat("SILVERFISH", 0.2375f, 0f),
            seat("SKELETON", 1.99f, 0f),
            seat("SKELETON_HORSE", 1.31875f, 0f),
            seat("SNIFFER", 2.09375f, 0f),
            seat("SPIDER", 0.765f, 0f),
            seat("STRAY", 1.99f, 0f),
            seat("TRADER_LLAMA", 1.37f, -0.3f),
            seat("TURTLE", 0.55625f, -0.25f),
            seat("VEX", 0.7375f, 0f),
            seat("VILLAGER", 1.95f, 0f),
            seat("VINDICATOR", 2f, 0f),
            seat("WANDERING_TRADER", 1.95f, 0f),
            seat("WARDEN", 3.15f, 0f),
            seat("WITCH", 2.2625f, 0f),
            seat("WOLF", 0.81875f, -0.0625f),
            seat("ZOGLIN", 1.49375f, 0f),
            seat("ZOMBIE", 2.0125f, 0f),
            seat("ZOMBIE_HORSE", 1.31875f, 0f),
            seat("ZOMBIE_NAUTILUS", 1.1375f, 0f),
            seat("ZOMBIE_VILLAGER", 2.125f, 0f),
            seat("ZOMBIFIED_PIGLIN", 2f, 0f)
    );

    /** Vehicles that Bedrock or Geyser place differently as a whole; Geyser's own seats stay. */
    private static final Set<String> GEYSER = Set.of("PLAYER", "MANNEQUIN", "ARMOR_STAND", "HAPPY_GHAST", "CAMEL", "CAMEL_HUSK", "ENDER_DRAGON");

    private JavaSeats() {}

    /**
     * The seat on a living mob, or null to keep Geyser's.
     *
     * @param type the Java entity type's name
     * @param height the mob's height now (babies, scale and slime sizes included)
     * @param adultHeight the height of its type
     */
    public static Vector3f of(String type, float height, float adultHeight) {
        if (GEYSER.contains(type) || !(height > 0) || !(adultHeight > 0)) return null;
        Vector3f seat = SEATS.get(type);
        return seat == null ? Vector3f.from(0, height, 0) : seat.mul(height / adultHeight);
    }

    private static Map.Entry<String, Vector3f> seat(String type, float y, float z) {
        return Map.entry(type, Vector3f.from(0, y, z));
    }
}
