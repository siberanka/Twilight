/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.text;

import com.siberanka.twilight.geyser.HeadTextures;

import java.util.Locale;
import java.util.UUID;

/** Names and validates player head sprite paths. */
public final class HeadSprites {
    /** Atlas used for player heads. */
    public static final String ATLAS = "twilight:heads";

    private HeadSprites() {}

    /** Returns the preferred sprite path for a profile, or null if it has no usable identity. */
    public static String path(String name, UUID id, String textures, boolean hat) {
        String hash = HeadTextures.fromValue(textures);
        String path;
        if (hash != null) {
            path = "t/" + hash;
        } else if (id != null) {
            path = "u/" + id.toString().replace("-", "");
        } else if (HeadTextures.name(name)) {
            path = "n/" + name.toLowerCase(Locale.ROOT);
        } else {
            return null;
        }
        return hat ? path + "/hat" : path;
    }

    /** A validated head identity and its hat setting. */
    public record Head(char kind, String value, boolean hat) {}

    /** Parses a head sprite path, or returns null for an invalid path. */
    public static Head parse(String sprite) {
        if (sprite == null) return null;
        String path = sprite.startsWith("minecraft:") ? sprite.substring("minecraft:".length()) : sprite;
        String[] parts = path.split("/", -1);
        if (parts.length != 2 && parts.length != 3) return null;
        if (parts.length == 3 && !parts[2].equals("hat")) return null;
        if (parts[0].length() != 1) return null;
        char kind = parts[0].charAt(0);
        String value = parts[1];
        boolean valid = switch (kind) {
            case 't' -> HeadTextures.valid(value);
            case 'u' -> value.matches("[0-9a-f]{32}");
            case 'n' -> value.matches("[a-z0-9_]{3,16}");
            default -> false;
        };
        return valid ? new Head(kind, value, parts.length == 3) : null;
    }
}
