/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ModelSourceTest {
    @Test
    void aSourceThatCannotResendDoesNothing() {
        ModelSource source = new ModelSource() {
            @Override public String provider() { return "x"; }
            @Override public boolean available() { return true; }
            @Override public ModelSnapshot snapshot(org.bukkit.entity.Entity entity) { return null; }
            @Override public void listen(org.bukkit.plugin.Plugin owner, java.util.function.Consumer<org.bukkit.entity.Entity> added, java.util.function.Consumer<org.bukkit.entity.Entity> removed) {}
        };
        assertDoesNotThrow(() -> source.resend(null, java.util.UUID.randomUUID()));
    }

    @Test
    void reflectedMethodsFollowTheReloadedProviderClass() throws Exception {
        String name = ReloadableModel.class.getName();
        byte[] classBytes;
        try (var input = ReloadableModel.class.getResourceAsStream("/" + name.replace('.', '/') + ".class")) {
            classBytes = input.readAllBytes();
        }
        class ProviderLoader extends ClassLoader {
            Class<?> loadProvider() {
                return defineClass(name, classBytes, 0, classBytes.length);
            }
        }
        Object first = new ProviderLoader().loadProvider().getConstructor().newInstance();
        Object reloaded = new ProviderLoader().loadProvider().getConstructor().newInstance();

        assertNotSame(first.getClass(), reloaded.getClass());
        assertEquals("bear", Reflect.call(first, "model"));
        assertEquals("bear", Reflect.call(reloaded, "model"));
    }

    public static class ReloadableModel {
        public String model() { return "bear"; }
    }

    @Test
    void boneIdsOfSeveralLiveModelsAreCheckedTogether() {
        assertTrue(BoneLinks.linked(java.util.List.of(Set.of(1, 2), Set.of(40)), 40));
        assertFalse(BoneLinks.linked(java.util.List.of(Set.of(1, 2), Set.of(40)), 41));
    }
}
