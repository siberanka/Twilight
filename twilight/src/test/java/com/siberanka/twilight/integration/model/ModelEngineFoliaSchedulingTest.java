/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import org.bukkit.Location;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;

class ModelEngineFoliaSchedulingTest {
    private final Location oldRegion = new Location(null, 0, 64, 0);
    private final Location newRegion = new Location(null, 1024, 64, 0);

    @Test void skipsOldRegionAndReadsWhenRetriedInNewRegion() {
        var position = new AtomicReference<>(oldRegion);
        Runnable queued = () -> EntityModelRuntime.refreshAtOwnedLocation(position::get, oldRegion::equals,
                () -> fail("The previous region must not read model state"),
                snapshot -> fail("The previous region must not publish"));
        position.set(newRegion);
        queued.run();

        var publications = new AtomicInteger();
        EntityModelRuntime.refreshAtOwnedLocation(position::get, newRegion::equals, () -> null,
                snapshot -> publications.incrementAndGet());
        assertEquals(1, publications.get());
    }

    @Test void discardsSnapshotIfModelMovesDuringRead() {
        var position = new AtomicReference<>(oldRegion);
        EntityModelRuntime.refreshAtOwnedLocation(position::get, oldRegion::equals, () -> {
            position.set(newRegion);
            return null;
        }, snapshot -> fail("A stale region must not publish"));
        assertEquals(newRegion, position.get());
    }

    @Test void skipsModelWithNoLocation() {
        EntityModelRuntime.refreshAtOwnedLocation(() -> null, location -> fail("No location to check"),
                () -> fail("No owning region"), snapshot -> fail("No owning region"));
    }

    @Test void aTransientRendererReadDoesNotPublishRemoval() {
        EntityModelRuntime.refreshAtOwnedLocation(() -> oldRegion, oldRegion::equals, () -> {
            throw new java.util.ConcurrentModificationException();
        }, snapshot -> fail("A failed read cannot retire the active mark"));
    }
}
