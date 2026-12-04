/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import org.bukkit.entity.Entity;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.*;

class BetterModelCarrierLookupTest {
    private static Entity entity() {
        return (Entity) Proxy.newProxyInstance(Entity.class.getClassLoader(), new Class<?>[]{Entity.class}, (p, m, a) -> null);
    }

    /** BetterModel's BaseEntity: platform() answers a PlatformEntity whose source() is the Bukkit entity. */
    public static final class Platform {
        private final Entity entity;
        Platform(Entity entity) { this.entity = entity; }
        public Entity source() { return entity; }
    }

    public static final class Wrapper {
        private final Platform platform;
        Wrapper(Entity entity) { platform = new Platform(entity); }
        public Platform platform() { return platform; }
    }

    public static final class Direct {
        private final Entity entity;
        Direct(Entity entity) { this.entity = entity; }
        public Entity source() { return entity; }
    }

    @Test void theCarrierComesFromThePlatformEntityWithoutAnyServerLookup() {
        Entity carrier = entity();
        assertSame(carrier, BetterModelSource.bukkitEntity(new Wrapper(carrier)));
    }

    @Test void aWrapperThatExposesTheEntityDirectlyIsUsed() {
        Entity carrier = entity();
        assertSame(carrier, BetterModelSource.bukkitEntity(new Direct(carrier)));
    }

    @Test void unknownWrappersAnswerNull() {
        assertNull(BetterModelSource.bukkitEntity(new Object()));
        assertNull(BetterModelSource.bukkitEntity(null));
    }

    public record Tracker(Wrapper sourceEntity, boolean isClosed) {
        public String name() { return "model"; }
        public Rotation rotation() { return new Rotation(120f); }
    }

    public record Rotation(float y) {}

    @Test void aRetiredTrackerCannotBeReusedForAReplacementEntity() {
        Entity original = entity(), replacement = entity();
        assertTrue(BetterModelSource.currentCarrier(new Tracker(new Wrapper(original), false), original));
        assertFalse(BetterModelSource.currentCarrier(new Tracker(new Wrapper(original), false), replacement));
        assertFalse(BetterModelSource.currentCarrier(new Tracker(new Wrapper(original), true), original));
    }

    @Test void aCarrierWithoutIndependentHeadYawFollowsTheSmoothedBody() {
        Entity carrier = (Entity) Proxy.newProxyInstance(Entity.class.getClassLoader(), new Class<?>[]{Entity.class}, (p, m, a) -> switch (m.getName()) {
            case "getLocation" -> new org.bukkit.Location(null, 0, 0, 0, 90f, 0f);
            case "getBoundingBox" -> new org.bukkit.util.BoundingBox(0, 0, 0, 1, 1, 1);
            case "getEntityId" -> 1;
            default -> null;
        });
        var model = new BetterModelSource(null).read(new Tracker(new Wrapper(carrier), false), carrier, null);
        assertEquals(0f, model.headYaw());
        assertEquals(120f, model.bodyYaw());
        assertEquals(90f, model.carrierYaw());
    }
}
