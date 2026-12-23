/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight;

import com.siberanka.twilight.geyser.RefreshNotice;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RuntimeRefreshOptionsTest {
    @Test
    void bundledOptionsDefaultToAutoAndNotify() throws Exception {
        String bundled;
        try (var resource = getClass().getResourceAsStream("/config.yml")) {
            bundled = new String(Objects.requireNonNull(resource).readAllBytes(), StandardCharsets.UTF_8);
        }
        YamlConfiguration config = new YamlConfiguration();
        config.loadFromString(bundled);
        assertEquals("auto", config.getString("geyser.runtime-refresh"));
        assertEquals("notify", config.getString("geyser.runtime-refresh-players"));
    }

    @Test
    void noticeModeUsesDefaultForUnknownValues() {
        assertEquals(RefreshNotice.Mode.NOTIFY, RefreshNotice.Mode.of(null));
        assertEquals(RefreshNotice.Mode.NOTIFY, RefreshNotice.Mode.of("unknown"));
        assertEquals(RefreshNotice.Mode.NOTIFY, RefreshNotice.Mode.of("notify"));
        assertEquals(RefreshNotice.Mode.RECONNECT, RefreshNotice.Mode.of(" RECONNECT "));
        assertEquals(RefreshNotice.Mode.SILENT, RefreshNotice.Mode.of("silent"));
    }
}
