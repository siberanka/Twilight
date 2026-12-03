/*
 * Copyright (c) 2026 siberanka.
 * Licensed under the Twilight License (PolyForm Noncommercial 1.0.0 with additional terms); see LICENSE.
 */
package com.siberanka.twilight.integration.model;

import java.util.UUID;

import org.cloudburstmc.protocol.bedrock.data.entity.EntityLinkData;

/** Identity rules for retargeting entities that Geyser looks up by Java id. */
final class EntityTargets {
    private EntityTargets() {}

    static EntityLinkData ridingLink(long vehicle, long passenger, int seat) {
        return new EntityLinkData(vehicle, passenger,
                seat == 0 ? EntityLinkData.Type.RIDER : EntityLinkData.Type.PASSENGER, false, false, 0f);
    }

    /**
     * Whether an entity found by Java id is still the one a mark of {@code scope} and {@code uuid} describes. The lookup runs on the
     * session's thread, after the caller checked the scope: when the player switched server in between, the same Java id belongs to
     * another entity of the new server, which must never be retargeted into a model of the old one.
     */
    static boolean same(String scope, String scopeNow, UUID uuid, UUID entityUuid) {
        return scope != null && scope.equals(scopeNow) && uuid != null && uuid.equals(entityUuid);
    }
}
