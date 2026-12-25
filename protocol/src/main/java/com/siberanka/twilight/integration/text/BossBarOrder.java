/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.text;

import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Java's order of boss bars. Geyser creates a session's bars again when the player has joined and after every world
 * change, in the order of a hash map, and Bedrock stacks them as they come. A map that keeps the order in which the
 * server added them puts them in Java's order.
 */
final class BossBarOrder {
    private BossBarOrder() { }

    /** Replaces the cache's map; called on the session's own thread, before Geyser adds a bar. */
    static void keep(Object entityCache) throws ReflectiveOperationException {
        Field field = entityCache.getClass().getDeclaredField("bossBars");
        if (field.getType() != Map.class) return;
        field.setAccessible(true);
        Map<?, ?> bars = (Map<?, ?>) field.get(entityCache);
        if (bars != null && !(bars instanceof LinkedHashMap)) field.set(entityCache, new LinkedHashMap<>(bars));
    }
}
