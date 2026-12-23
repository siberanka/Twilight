/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.mob;

import com.siberanka.twilight.geyser.ContentGenerations;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class TridentGenerationTest {
    @TempDir Path root;

    @Test void selectionStaysPinnedAcrossCommitAndRollback() {
        var empty = new TridentProjectileBridge.Catalog(Map.of(), false);
        var first = new TridentProjectileBridge.Catalog(Map.of("cmd=7", 1), false);
        var second = new TridentProjectileBridge.Catalog(Map.of("cmd=7", 2), true);
        var generations = new ContentGenerations<>(empty);
        Object old = new Object();
        Object fresh = new Object();
        generations.define(first);
        generations.pin(old);
        generations.define(second);
        generations.rollback();
        assertEquals(1, TridentProjectileBridge.select(generations.active().selectors(), null, 7));
        generations.define(second);
        generations.commit();
        generations.pin(fresh);
        assertEquals(1, TridentProjectileBridge.select(generations.of(old).selectors(), null, 7));
        assertEquals(2, TridentProjectileBridge.select(generations.of(fresh).selectors(), null, 7));
    }

    @Test void unreadableRefreshKeepsCatalog() {
        var previous = new TridentProjectileBridge.Catalog(Map.of("cmd=7", 1), false);
        var warnings = new AtomicInteger();
        assertSame(previous, TridentProjectileBridge.refreshCatalog(root.resolve("missing.zip"), previous, failure -> warnings.incrementAndGet()));
        assertEquals(1, warnings.get());
    }

    @Test void emptyCatalogStartsOnlyWhenRefreshable() {
        var empty = new TridentProjectileBridge.Catalog(Map.of(), false);
        assertFalse(TridentProjectileBridge.shouldStart(empty, false));
        assertTrue(TridentProjectileBridge.shouldStart(empty, true));
    }
}
