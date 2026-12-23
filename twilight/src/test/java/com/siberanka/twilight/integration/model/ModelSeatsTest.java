/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import org.geysermc.mcprotocollib.protocol.data.game.entity.type.EntityType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelSeatsTest {
    @Test
    void correctsOnlyCloudInteractionSeats() {
        assertEquals(0.5f, ModelSeats.seat(EntityType.AREA_EFFECT_CLOUD, EntityType.INTERACTION, 0.5f));
        assertTrue(Float.isNaN(ModelSeats.seat(EntityType.AREA_EFFECT_CLOUD, EntityType.PLAYER, 0.5f)));
        assertTrue(Float.isNaN(ModelSeats.seat(EntityType.ARMOR_STAND, EntityType.INTERACTION, 0.5f)));
        assertTrue(Float.isNaN(ModelSeats.seat(EntityType.AREA_EFFECT_CLOUD, EntityType.ITEM_DISPLAY, 0.5f)));
    }
}
