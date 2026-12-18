/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.mob;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class RiptideLaunchTest {
    private static final float EPSILON = 1.0e-5f;

    @Test
    void strengthGrowsByThreeQuartersPerLevel() {
        assertEquals(1.5f, RiptideLaunch.launch(0, 0, 1).z(), EPSILON);
        assertEquals(2.25f, RiptideLaunch.launch(0, 0, 2).z(), EPSILON);
        assertEquals(3.0f, RiptideLaunch.launch(0, 0, 3).z(), EPSILON);
    }

    @Test
    void followsTheLookDirection() {
        RiptideLaunch.Launch west = RiptideLaunch.launch(90, 0, 3);
        assertEquals(-3.0f, west.x(), EPSILON);
        assertEquals(0.0f, west.y(), EPSILON);
        assertEquals(0.0f, west.z(), EPSILON);
        assertEquals(3.0f, RiptideLaunch.launch(0, -90, 3).y(), EPSILON);
        assertEquals(-3.0f, RiptideLaunch.launch(0, 90, 3).y(), EPSILON);
        RiptideLaunch.Launch diagonal = RiptideLaunch.launch(-45, -30, 1);
        double length = Math.sqrt(diagonal.x() * diagonal.x() + diagonal.y() * diagonal.y() + diagonal.z() * diagonal.z());
        assertEquals(1.5, length, EPSILON);
    }

    @Test
    void noLaunchWithoutRiptideOrWithBrokenAngles() {
        assertNull(RiptideLaunch.launch(0, 0, 0));
        assertNull(RiptideLaunch.launch(0, 0, -2));
        assertNull(RiptideLaunch.launch(Float.NaN, 0, 3));
        assertNull(RiptideLaunch.launch(0, Float.POSITIVE_INFINITY, 3));
    }

    @Test
    void absurdLevelsAreCapped() {
        assertEquals(0.75f * 256, RiptideLaunch.launch(0, 0, 100000).z(), 1.0e-3f);
    }
}
