/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.mob;

/** Calculates Java's Riptide launch in the player's look direction. */
public final class RiptideLaunch {
    private RiptideLaunch() {
    }

    /** The launch velocity in blocks per tick. */
    public record Launch(float x, float y, float z) {
    }

    /** Calculates a launch with strength 0.75 per level plus 0.75. */
    public static Launch launch(float yawDegrees, float pitchDegrees, int riptideLevel) {
        if (riptideLevel <= 0 || !Float.isFinite(yawDegrees) || !Float.isFinite(pitchDegrees)) return null;
        double yaw = Math.toRadians(yawDegrees);
        double pitch = Math.toRadians(pitchDegrees);
        double strength = 0.75 * (1 + Math.min(riptideLevel, 255));
        return new Launch((float) (-Math.sin(yaw) * Math.cos(pitch) * strength),
                (float) (-Math.sin(pitch) * strength),
                (float) (Math.cos(yaw) * Math.cos(pitch) * strength));
    }
}
