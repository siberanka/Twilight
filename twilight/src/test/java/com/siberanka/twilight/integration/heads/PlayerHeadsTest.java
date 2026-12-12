/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.heads;

import org.bukkit.Chunk;
import org.bukkit.block.BlockState;
import org.bukkit.block.Skull;
import org.bukkit.profile.PlayerProfile;
import org.bukkit.profile.PlayerTextures;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class PlayerHeadsTest {
    private static final String HASH = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";

    @Test
    void learnsSkullTextureFromChunk() throws Exception {
        List<String> found = new ArrayList<>();
        PlayerHeads.blocks(chunk(new BlockState[]{skull()}, false, new AtomicBoolean()), found);
        assertEquals(List.of(HASH), found);
    }

    @Test
    void ignoresOtherTileEntities() {
        BlockState other = proxy(BlockState.class, (object, method, args) -> null);
        List<String> found = new ArrayList<>();
        PlayerHeads.blocks(chunk(new BlockState[]{other}, false, new AtomicBoolean()), found);
        assertEquals(List.of(), found);
    }

    @Test
    void fallsBackToSpigotTileEntities() throws Exception {
        AtomicBoolean fallback = new AtomicBoolean();
        List<String> found = new ArrayList<>();
        PlayerHeads.blocks(chunk(new BlockState[]{skull()}, true, fallback), found);
        assertTrue(fallback.get());
        assertEquals(List.of(HASH), found);
    }

    private static Skull skull() throws Exception {
        URL skin = new URL("http://textures.minecraft.net/texture/" + HASH);
        PlayerTextures textures = proxy(PlayerTextures.class, (object, method, args) ->
                method.getName().equals("getSkin") ? skin : null);
        PlayerProfile profile = proxy(PlayerProfile.class, (object, method, args) ->
                method.getName().equals("getTextures") ? textures : null);
        return proxy(Skull.class, (object, method, args) ->
                method.getName().equals("getOwnerProfile") ? profile : null);
    }

    private static Chunk chunk(BlockState[] states, boolean missingPaperMethod, AtomicBoolean fallback) {
        return proxy(Chunk.class, (object, method, args) -> {
            if (method.getName().equals("getTileEntities")) {
                if (method.getParameterCount() > 0 && missingPaperMethod) throw new NoSuchMethodError();
                if (method.getParameterCount() == 0) fallback.set(true);
                return method.getParameterCount() == 2 ? List.of(states) : states;
            }
            return null;
        });
    }

    private static <T> T proxy(Class<T> type, java.lang.reflect.InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
    }
}
