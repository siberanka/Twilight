/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.conflicts;

import org.junit.jupiter.api.Test;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

final class ConflictSettingsTest {
    @Test
    void craftEngineValuesAndLegacyConstructor() {
        assertEquals(Owner.AUTO, ConflictSettings.parse(k -> null).craftEngine());
        assertEquals(Owner.TWILIGHT, ConflictSettings.parse(Map.<String, Object>of("craftengine-extension", "twilight")::get).craftEngine());
        assertEquals(Owner.OTHER, ConflictSettings.parse(Map.<String, Object>of("craftengine-extension", "other")::get).craftEngine());
        assertEquals(Owner.AUTO, ConflictSettings.parse(Map.<String, Object>of("craftengine-extension", "AUTO")::get).craftEngine());
        var error = assertThrows(IllegalArgumentException.class,
                () -> ConflictSettings.parse(Map.<String, Object>of("craftengine-extension", "invalid")::get));
        assertTrue(error.getMessage().contains("integrations.conflicts.craftengine-extension"));
        assertEquals(Owner.AUTO, new ConflictSettings(true, Owner.AUTO, Owner.AUTO, ConflictSettings.Foreign.REPORT, 10).craftEngine());
    }
}
