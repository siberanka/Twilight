/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.display;

/** Java display timing: only start-delay metadata resets the interpolation clock. */
final class DisplayTiming {
    private long startNanos, durationNanos;
    private boolean started;

    /** Records the timing metadata of an update that arrived at {@code now} (nanoseconds). */
    void update(Integer durationTicks, Integer delayTicks, long now) {
        if (delayTicks != null) {
            startNanos = now + Math.clamp(delayTicks, -72_000, 72_000) * 50_000_000L;
            started = true;
        }
        if (durationTicks != null) durationNanos = Math.clamp(durationTicks, 0, 72_000) * 50_000_000L;
    }

    /** The interpolation length in seconds. */
    float seconds() { return durationNanos / 1_000_000_000f; }

    /** Seconds from {@code now} until the interpolation starts (negative once it has), or minus its length when no update set a start. */
    float delay(long now) {
        return started ? (float) Math.clamp((startNanos - now) / 1_000_000_000d, -3600, 3600) : -seconds();
    }
}
