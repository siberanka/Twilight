/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.text;

/**
 * How the Geyser of this process shows text displays. Refers to Geyser only by name: a backend whose Geyser runs on
 * the proxy asks too.
 */
public final class GeyserTextDisplays {
    private GeyserTextDisplays() { }

    /** Whether this Geyser draws text displays as text shapes (2.12 and newer; earlier builds use name tags). */
    static boolean shapes() {
        try {
            Class<?> display = Class.forName("org.geysermc.geyser.entity.type.TextDisplayEntity", false,
                    GeyserTextDisplays.class.getClassLoader());
            display.getMethod("updatePrimitiveText");
            Class.forName("org.cloudburstmc.protocol.bedrock.data.debugshape.DebugText", false,
                    GeyserTextDisplays.class.getClassLoader()).getMethod("setBackgroundColor", java.awt.Color.class);
            return true;
        } catch (ReflectiveOperationException | LinkageError missing) {
            return false;
        }
    }

    /** Whether this process runs a Geyser that shows text displays as name tags, with Bedrock's box behind them (2.11). */
    public static boolean nameTags() {
        try {
            Class.forName("org.geysermc.geyser.entity.type.TextDisplayEntity", false, GeyserTextDisplays.class.getClassLoader());
            return !shapes();
        } catch (ClassNotFoundException | LinkageError elsewhere) {
            return false;
        }
    }
}
