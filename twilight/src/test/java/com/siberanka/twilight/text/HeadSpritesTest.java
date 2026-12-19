/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.text;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class HeadSpritesTest {
    @Test
    void pathPrefersTexturesThenIdThenName() {
        String json = "{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/0123456789abcdef0123456789abcdef\"}}}";
        String textures = Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
        UUID id = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");
        assertEquals("t/0123456789abcdef0123456789abcdef", HeadSprites.path("Notch", id, textures, false));
        assertEquals("u/069a79f444e94726a5befca90e38aaf5", HeadSprites.path(null, id, null, false));
        assertEquals("n/notch", HeadSprites.path("Notch", null, null, false));
        assertEquals("n/notch/hat", HeadSprites.path("Notch", null, null, true));
        assertNull(HeadSprites.path("a b", null, null, false));
    }

    @Test
    void parseAcceptsOnlyWellFormedPaths() {
        assertEquals(new HeadSprites.Head('n', "notch", true), HeadSprites.parse("minecraft:n/notch/hat"));
        assertEquals(new HeadSprites.Head('u', "069a79f444e94726a5befca90e38aaf5", false),
                HeadSprites.parse("u/069a79f444e94726a5befca90e38aaf5"));
        assertEquals(new HeadSprites.Head('t', "0123456789abcdef0123456789abcdef", false),
                HeadSprites.parse("t/0123456789abcdef0123456789abcdef"));
        assertNull(HeadSprites.parse("x/notch"));
        assertNull(HeadSprites.parse("n/no"));
        assertNull(HeadSprites.parse("n/notch/cap"));
        assertNull(HeadSprites.parse("u/123"));
        assertNull(HeadSprites.parse("n/notch/hat/extra"));
    }

    @Test
    void keysRoundTripThroughSpriteFonts() {
        assertEquals("twilight:heads|minecraft:n/notch/hat", SpriteFonts.key(HeadSprites.ATLAS, "n/notch/hat"));
        assertNotNull(SpriteFonts.font(HeadSprites.ATLAS, "n/notch/hat"));
    }
}
