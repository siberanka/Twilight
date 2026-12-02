package com.siberanka.twilight.integration.display;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DisplayTimingTest {
    private static final long SECOND = 1_000_000_000L;

    @Test void startMetadataSetsTheClockAndDelayCountsDownFromTheFlush() {
        DisplayTiming timing = new DisplayTiming();
        timing.update(20, 10, 0);
        assertEquals(1f, timing.seconds());
        assertEquals(.5f, timing.delay(0));
        assertEquals(.25f, timing.delay(SECOND / 4), 1e-6);
        assertEquals(-.5f, timing.delay(SECOND), 1e-6);
    }

    @Test void aPoseWithoutStartMetadataDoesNotRestartTheClock() {
        DisplayTiming timing = new DisplayTiming();
        timing.update(20, 0, 0);
        timing.update(null, null, SECOND / 2);
        assertEquals(-.5f, timing.delay(SECOND / 2), 1e-6);
    }

    @Test void neverStartedIsAlreadyComplete() {
        DisplayTiming timing = new DisplayTiming();
        timing.update(20, null, 0);
        assertEquals(-1f, timing.delay(SECOND));
        timing.update(0, null, SECOND);
        assertEquals(0f, timing.seconds());
    }

    @Test void hugeValuesAreClamped() {
        DisplayTiming timing = new DisplayTiming();
        timing.update(1_000_000, -20, 0);
        assertEquals(3600f, timing.seconds());
        assertEquals(-1f, timing.delay(0));
        timing.update(null, -1_000_000, 0);
        assertEquals(3600f, timing.delay(0) * -1, 0f);
    }
}
