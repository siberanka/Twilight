/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.proxy;

import com.siberanka.twilight.protocol.PackChannel;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SpriteSightingsTest {
    private static final PackChannel.Key KEY = PackChannel.Key.derive("a-shared-secret-for-tests");

    @Test void reportsEachValidSpriteOncePerServerSignedAndKeepsWhatCouldNotBeSent() {
        SpriteSightings sightings = new SpriteSightings();
        sightings.seen("Survival", "minecraft:blocks|minecraft:block/stone");
        sightings.seen("survival", "minecraft:blocks|minecraft:block/stone");
        sightings.seen("survival", "minecraft:items|minecraft:item/diamond");
        sightings.seen("survival", "not a key");
        sightings.seen("survival", "minecraft:blocks|Bad Sprite");
        assertEquals(2, sightings.pending());
        sightings.flush(server -> KEY, (server, message) -> false);
        assertEquals(2, sightings.pending());
        Set<String> sent = new HashSet<>();
        sightings.flush(server -> KEY, (server, message) -> {
            assertEquals("survival", server);
            PackChannel.Sprites sprites = assertInstanceOf(PackChannel.Sprites.class,
                    PackChannel.read(message, List.of(KEY), System.currentTimeMillis()));
            sent.addAll(sprites.keys());
            return true;
        });
        assertEquals(Set.of("minecraft:blocks|minecraft:block/stone", "minecraft:items|minecraft:item/diamond"), sent);
        assertEquals(0, sightings.pending());
        sightings.seen("survival", "minecraft:blocks|minecraft:block/stone");
        assertEquals(0, sightings.pending());
    }

    @Test void boundsSpritesPerServer() {
        SpriteSightings sightings = new SpriteSightings();
        for (int i = 0; i < 1100; i++) {
            sightings.seen("survival", "minecraft:blocks|minecraft:block/s" + i);
        }
        assertEquals(1024, sightings.pending());
        int[] messages = {0};
        while (sightings.pending() > 0) {
            sightings.flush(server -> KEY, (server, message) -> {
                PackChannel.Sprites sprites = assertInstanceOf(PackChannel.Sprites.class,
                        PackChannel.read(message, List.of(KEY), System.currentTimeMillis()));
                assertEquals(64, sprites.keys().size());
                messages[0]++;
                return true;
            });
        }
        // 1024 keys divided into batches of 64 produce 16 messages.
        assertEquals(16, messages[0]);
    }

    @Test void nothingIsSentWithoutASecret() {
        SpriteSightings sightings = new SpriteSightings();
        sightings.seen("survival", "minecraft:blocks|minecraft:block/stone");
        sightings.flush(server -> null, (server, message) -> {
            fail();
            return true;
        });
        assertEquals(1, sightings.pending());
    }
}
