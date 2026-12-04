/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EntityModelCatalogPendingTest {
    private static String manifest(String id, int max) {
        return "{\"models\":[{\"id\":\"" + id + "\",\"source\":\"bettermodel/bear.bbmodel\",\"key\":\"bear\",\"name\":\"bear\","
                + "\"mode\":\"entity\",\"properties\":[{\"name\":\"twilight:a0\",\"type\":\"int\",\"min\":0,\"max\":" + max + ",\"default\":0}],"
                + "\"animations\":[],\"bones\":[{\"name\":\"root\",\"bone\":\"root\",\"parent\":-1,\"kind\":\"normal\",\"bit\":0,"
                + "\"visible\":true,\"bits\":[0]}]}]}";
    }

    @Test void aPackBuiltAfterGeyserStartedNeedsARestartForEveryModel() throws IOException {
        var built = EntityModelCatalog.parse(manifest("twilight:m_abc", 255));
        assertEquals(1, built.missingFrom(EntityModelCatalog.EMPTY, Set.of()));
    }

    @Test void registeredModelsNeedNoRestart() throws IOException {
        var built = EntityModelCatalog.parse(manifest("twilight:m_abc", 255));
        assertEquals(0, built.missingFrom(built, Set.of("twilight:m_abc")));
    }

    @Test void aNewModelOrChangedPropertiesNeedARestart() throws IOException {
        var registered = EntityModelCatalog.parse(manifest("twilight:m_abc", 255));
        assertEquals(1, EntityModelCatalog.parse(manifest("twilight:m_new", 255)).missingFrom(registered, Set.of("twilight:m_abc")));
        assertEquals(1, EntityModelCatalog.parse(manifest("twilight:m_abc", 1023)).missingFrom(registered, Set.of("twilight:m_abc")));
        assertEquals(1, registered.missingFrom(registered, Set.of()));
    }

    @Test void mergingKeepsBothSetsAndTheNewerModelWins() throws IOException {
        var served = EntityModelCatalog.parse(manifest("twilight:m_abc", 255));
        var newer = EntityModelCatalog.parse(manifest("twilight:m_abc", 1023));
        var merged = served.with(newer);
        assertEquals(1023, merged.byId("twilight:m_abc").properties().getFirst().max());
        var other = served.with(EntityModelCatalog.parse(manifest("twilight:m_new", 255)));
        assertEquals(Set.of("twilight:m_abc", "twilight:m_new"), other.models().keySet());
        assertEquals(Set.of("bettermodel/bear.bbmodel"), other.listedSources());
        assertEquals(2, other.byKey("bear").size());
    }
}
