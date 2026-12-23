/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.display;

import org.cloudburstmc.math.vector.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class JavaSeatsTest {
    @Test void mobsUseJavasPassengerPoint() {
        assertEquals(Vector3f.from(0, 0.86875f, 0), JavaSeats.of("PIG", 0.9f, 0.9f));
        assertEquals(Vector3f.from(0, 2.0125f, 0), JavaSeats.of("ZOMBIE", 1.95f, 1.95f));
        assertEquals(Vector3f.from(0, 0.6375f, -0.25f), JavaSeats.of("FOX", 0.7f, 0.7f));
    }

    @Test void otherMobsCarryAtTheTopOfTheirHitbox() {
        assertEquals(Vector3f.from(0, 1.7f, 0), JavaSeats.of("CREEPER", 1.7f, 1.7f));
        assertEquals(Vector3f.from(0, 1.04f, 0), JavaSeats.of("SLIME", 1.04f, 0.52f));
    }

    @Test void babiesAndScaleMoveTheSeat() {
        assertEquals(1.00625f, JavaSeats.of("ZOMBIE", 0.975f, 1.95f).getY(), 1e-5);
        assertEquals(1.7375f, JavaSeats.of("PIG", 1.8f, 0.9f).getY(), 1e-5);
    }

    @Test void geyserKeepsVehiclesItPlacesItself() {
        for (String type : new String[]{"PLAYER", "ARMOR_STAND", "HAPPY_GHAST", "CAMEL"}) assertNull(JavaSeats.of(type, 1.8f, 1.8f));
        assertNull(JavaSeats.of("ZOMBIE", 0, 1.95f));
    }
}
