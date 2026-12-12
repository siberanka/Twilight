/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

import com.siberanka.twilight.compiler.BuildResult;
import java.nio.file.Path;
import java.util.List;

class BuildSuccessDecisionTest {
    @Test void recordsOnlyCompleteBuilds() {
        assertTrue(TwilightPlugin.recordAsSuccessful(result(false)));
        assertFalse(TwilightPlugin.recordAsSuccessful(result(true)));
    }

    private BuildResult result(boolean incomplete) {
        return new BuildResult(Path.of("pack"), 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
                List.of(), "", List.of(), incomplete);
    }
}

class RestartRequestTest {
    @Test void repeatedBuildsOnlyAnnounceNewReasonsAndARevertedModelClearsTheRequest() {
        var idle = new TwilightPlugin.RestartRequest(false, false, 0);
        var models = idle.afterDeployment(false, true, 10);
        assertTrue(models.addsReasonTo(idle));
        assertEquals(10L, models.since());
        var repeated = models.afterDeployment(false, true, 20);
        assertFalse(repeated.addsReasonTo(models));
        assertEquals(models, repeated);
        assertEquals(idle, repeated.afterDeployment(false, false, 30));

        var both = models.afterDeployment(true, true, 20);
        assertTrue(both.addsReasonTo(models));
        var itemsOnly = both.afterDeployment(false, false, 30);
        assertTrue(itemsOnly.items());
        assertFalse(itemsOnly.models());
        assertEquals(10L, itemsOnly.since());
        assertFalse(itemsOnly.addsReasonTo(both));
    }
}
