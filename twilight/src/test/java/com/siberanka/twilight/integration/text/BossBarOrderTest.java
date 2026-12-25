/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.text;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class BossBarOrderTest {
    static final class Cache {
        private final Map<String, Integer> bossBars = new HashMap<>();
    }

    @Test
    void keepsTheOrderInWhichTheServerAddedTheBars() throws Exception {
        Cache cache = new Cache();
        cache.bossBars.put("first", 0);
        BossBarOrder.keep(cache);
        List<String> added = new ArrayList<>(List.of("first"));
        var field = Cache.class.getDeclaredField("bossBars");
        field.setAccessible(true);
        @SuppressWarnings("unchecked") Map<String, Integer> bars = (Map<String, Integer>) field.get(cache);
        for (int index = 40; index > 0; index--) { bars.put("bar" + index, index); added.add("bar" + index); }
        assertEquals(added, List.copyOf(bars.keySet()));
        BossBarOrder.keep(cache);
        assertSame(bars, field.get(cache));
    }
}
