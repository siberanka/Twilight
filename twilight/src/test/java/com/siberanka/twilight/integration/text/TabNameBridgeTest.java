/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.text;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TabNameBridgeTest {
    @Test void recordsChangesAndRemovesNames() {
        TabNames names = new TabNames();
        UUID uuid = UUID.fromString("00000000-0000-0000-0000-000000000001");
        assertTrue(names.change(uuid, "\u00a7aRank"));
        assertEquals("\u00a7aRank", names.get(uuid));
        assertFalse(names.change(uuid, "\u00a7aRank"));
        assertTrue(names.change(uuid, "Other"));
        assertEquals("Other", names.get(uuid));
        assertTrue(names.change(uuid, null));
        assertNull(names.get(uuid));
        assertFalse(names.change(uuid, null));
        assertFalse(names.change(uuid, ""));
    }

    @Test void namesHaveNoCodesAndNoPackImages() {
        assertEquals("[VIP] .Name (0)", TabNames.plain("\u00a7r\u00a78[\u00a7r\u00a7cV\u00a7uIP\u00a78]\u00a7r .Name (0)"));
        assertEquals("Rank Name", TabNames.plain("\ue0a1 Rank \ue0a2 Name\uf801"));
        assertEquals("Name", TabNames.plain("Name\u00a7"));
        assertNull(TabNames.plain("\u00a7a\ue0a1 "));
        assertNull(TabNames.plain(null));
    }

    @Test void doesNotResendWhenBoundedMapRejectsName() {
        TabNames names = new TabNames();
        for (int i = 0; i < 4096; i++) names.put(new UUID(0, i), "name");
        UUID extra = new UUID(0, 4096);
        assertFalse(names.change(extra, "extra"));
        assertNull(names.get(extra));
        assertEquals(4096, names.size());
    }
}
