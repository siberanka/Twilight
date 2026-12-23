/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.mob;

import com.siberanka.twilight.geyser.ContentGenerations;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class MobSkinGenerationTest {
    @TempDir Path root;

    private MobSkinCatalog catalog(int id) {
        var choice = new MobSkinCatalog.Choice(id, 1);
        var rule = new MobSkinCatalog.Rule(null, Set.of(), null, List.of(choice));
        return new MobSkinCatalog(Map.of("minecraft:cow", new MobSkinCatalog.Mob("minecraft:cow", List.of(rule))));
    }

    @Test void selectionStaysPinnedAcrossCommitAndRollback() {
        var generations = new ContentGenerations<>(catalog(0));
        Object old = new Object();
        Object fresh = new Object();
        generations.define(catalog(1));
        generations.pin(old);
        generations.define(catalog(2));
        generations.rollback();
        assertEquals(1, generations.active().mobs().get("minecraft:cow").select(new UUID(0, 0), null, null, Set.of()));
        generations.define(catalog(2));
        generations.commit();
        generations.pin(fresh);
        assertEquals(1, generations.of(old).mobs().get("minecraft:cow").select(new UUID(0, 0), null, null, Set.of()));
        assertEquals(2, generations.of(fresh).mobs().get("minecraft:cow").select(new UUID(0, 0), null, null, Set.of()));
    }

    @Test void unreadableRefreshKeepsCatalog() {
        var previous = catalog(1);
        var warnings = new AtomicInteger();
        assertSame(previous, MobSkinBridge.refreshCatalog(root.resolve("missing.zip"), previous, failure -> warnings.incrementAndGet()));
        assertEquals(1, warnings.get());
    }

    @Test void emptyCatalogStartsOnlyWhenRefreshable() {
        var empty = new MobSkinCatalog(Map.of());
        assertFalse(MobSkinBridge.shouldStart(empty, false));
        assertTrue(MobSkinBridge.shouldStart(empty, true));
    }
}
