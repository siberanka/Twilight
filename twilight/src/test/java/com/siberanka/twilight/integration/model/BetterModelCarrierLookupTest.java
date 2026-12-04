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
}
