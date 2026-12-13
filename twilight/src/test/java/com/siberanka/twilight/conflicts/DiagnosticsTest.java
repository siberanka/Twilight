/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.conflicts;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class DiagnosticsTest {
    @Test
    void rendersCraftEngineSetting() {
        var env = new Environment(false, "Paper", Set.of(), Set.of(), true, "", false, 0, false);
        var lines = Diagnostics.render("Twilight", env, Conflicts.assess(env, ConflictSettings.DEFAULTS),
                List.of(), List.of(), ConflictSettings.DEFAULTS);
        assertTrue(lines.stream().anyMatch(line -> line.contains("craftengine-extension=auto")));
    }
}
