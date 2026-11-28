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
    void boneIdsOfSeveralLiveModelsAreCheckedTogether() {
        assertTrue(BoneLinks.linked(java.util.List.of(Set.of(1, 2), Set.of(40)), 40));
        assertFalse(BoneLinks.linked(java.util.List.of(Set.of(1, 2), Set.of(40)), 41));
    }
}
