/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.settings;

import com.siberanka.twilight.config.BackendConfigCheck;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ModelsSectionTest {
    @Test
    void aFileThatStartsWithTheModelsSectionHasNoUnknownSettings() throws Exception {
        String defaults;
        try (InputStream in = ModelsSectionTest.class.getResourceAsStream("/config.yml")) {
            defaults = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        var plan = ConfigMaintenance.plan("models:\n  render: auto\n", defaults, new BackendConfigCheck(Path.of(".")), BackendConfigCheck.FREE_FORM);
        assertEquals(java.util.List.of(), plan.unknown());
        var full = ConfigMaintenance.plan(defaults, defaults, new BackendConfigCheck(Path.of(".")), BackendConfigCheck.FREE_FORM);
        assertEquals(java.util.List.of(), full.unknown());
    }
}
