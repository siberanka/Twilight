/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.deploy;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DeploymentResultTest {
    @Test void aRefreshReplacesTheRestartAdvice() {
        for (String advice : new String[]{". Restart the server to activate changed custom items; geyser reload is insufficient.",
                "; restart the server to activate changed custom items.", "."}) {
            var done = new DeploymentResult(true, null, null, List.of(), "Deployed 2 Twilight files" + advice, true).refreshed();
            assertEquals("Deployed 2 Twilight files. Geyser registered the changes without a restart.", done.message());
            assertFalse(done.restartRequired());
        }
    }
}
