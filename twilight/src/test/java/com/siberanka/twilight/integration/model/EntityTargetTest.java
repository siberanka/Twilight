/*
 * Copyright (c) 2026 siberanka.
 * Licensed under the Twilight License (PolyForm Noncommercial 1.0.0 with additional terms); see LICENSE.
 */
package com.siberanka.twilight.integration.model;

import org.cloudburstmc.protocol.bedrock.data.entity.EntityLinkData;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EntityTargetTest {
    private static final UUID MODEL = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-000000000002");

    @Test
    void retargetPreservesRiderAndPassengerSeatTypes() {
        assertEquals(new EntityLinkData(41, 42, EntityLinkData.Type.RIDER, false, false, 0f),
                EntityTargets.ridingLink(41, 42, 0));
        assertEquals(new EntityLinkData(41, 43, EntityLinkData.Type.PASSENGER, false, false, 0f),
                EntityTargets.ridingLink(41, 43, 1));
    }

    @Test
    void theMarkedEntityOnItsOwnServerIsTheTarget() {
        assertTrue(EntityTargets.same("lobby", "lobby", MODEL, MODEL));
    }

    @Test
    void anEntityOfTheServerThePlayerSwitchedToIsNeverRetargeted() {
        // Same Java id, looked up after the switch: another server, another entity.
        assertFalse(EntityTargets.same("lobby", "survival", MODEL, OTHER));
        assertFalse(EntityTargets.same("lobby", "survival", MODEL, MODEL));
        assertFalse(EntityTargets.same("lobby", "lobby", MODEL, OTHER));
    }

    @Test
    void nothingMatchesWhileTheScopeOrTheEntityIsUnknown() {
        assertFalse(EntityTargets.same("lobby", null, MODEL, MODEL));
        assertFalse(EntityTargets.same(null, "lobby", MODEL, MODEL));
        assertFalse(EntityTargets.same("lobby", "lobby", MODEL, null));
    }
}
