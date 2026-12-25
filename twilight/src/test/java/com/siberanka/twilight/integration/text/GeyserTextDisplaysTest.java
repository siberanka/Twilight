/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.text;

import org.junit.jupiter.api.Test;

import java.net.URL;
import java.net.URLClassLoader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GeyserTextDisplaysTest {
    /** Every build asks this, also on a backend without Geyser's classes (Geyser on the proxy). */
    @Test
    void answersWithoutGeyser() throws Exception {
        URL own = GeyserTextDisplays.class.getProtectionDomain().getCodeSource().getLocation();
        try (URLClassLoader backend = new URLClassLoader(new URL[]{own}, ClassLoader.getPlatformClassLoader())) {
            assertThrows(ClassNotFoundException.class,
                    () -> Class.forName("org.cloudburstmc.protocol.bedrock.packet.BedrockPacket", false, backend));
            Class<?> displays = Class.forName(GeyserTextDisplays.class.getName(), true, backend);
            assertEquals(false, displays.getMethod("nameTags").invoke(null));
        }
    }
}
