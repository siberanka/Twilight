/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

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

    @Test void onlyTheOfferedPackWithTheRegisteredLayoutCanShowTheModel() throws IOException {
        var served = EntityModelCatalog.parse(manifest("twilight:m_abc", 255));
        var model = served.byId("twilight:m_abc");
        assertTrue(served.supports(model));
        assertFalse(EntityModelCatalog.EMPTY.supports(model));
        assertFalse(EntityModelCatalog.parse(manifest("twilight:m_abc", 1023)).supports(model));
        assertFalse(EntityModelCatalog.parse(manifest("twilight:m_new", 255)).supports(model));
        assertTrue(served.forProviders(p -> p.equals("bettermodel")).supports(model));
        assertTrue(served.forProviders(p -> p.equals("modelengine")).isEmpty());
        assertTrue(served.forProviders(p -> p.equals("modelengine")).listedSources().isEmpty());
    }

    @Test void startupCatalogRequiresThePublishedResources(@TempDir Path dir) throws IOException {
        Path pack = dir.resolve("pack.zip");
        for (boolean texturePresent : List.of(false, true)) {
            try (var zip = new ZipOutputStream(Files.newOutputStream(pack))) {
                zip.putNextEntry(new ZipEntry(EntityModelCatalog.MANIFEST));
                zip.write(manifest("twilight:m_abc", 255).getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
                for (String path : List.of("entity/tw_m_abc.entity.json", "models/entity/tw_m_abc.geo.json",
                        "animations/tw_m_abc.animation.json", "render_controllers/tw_m_abc.json",
                        "textures/twilight/model/m_abc.png")) {
                    if (!texturePresent && path.endsWith(".png")) continue;
                    zip.putNextEntry(new ZipEntry(path));
                    zip.write(1);
                    zip.closeEntry();
                }
            }
            var catalog = EntityModelCatalog.read(pack);
            assertEquals(texturePresent, catalog.byId("twilight:m_abc") != null);
            assertEquals(Set.of("bettermodel/bear.bbmodel"), catalog.listedSources());
        }
    }

    @Test void definitionsRetainOnlyValidLayoutsAndNoListedSources() throws IOException {
        var valid = EntityModelCatalog.parse(manifest("twilight:m_abc", 255)).byId("twilight:m_abc");
        var invalidId = new EntityModelCatalog.Model("bad", valid.source(), valid.key(), valid.name(),
                valid.properties(), List.of(), List.of());
        var invalidProperty = new EntityModelCatalog.Model("twilight:m_bad", valid.source(), valid.key(), valid.name(),
                List.of(new EntityModelCatalog.Prop("invalid property", false, 0, 1, 0)), List.of(), List.of());
        var definitions = EntityModelCatalog.definitions(List.of(valid, invalidId, invalidProperty));
        assertEquals(Set.of(valid.id()), definitions.models().keySet());
        assertTrue(definitions.listedSources().isEmpty());
        assertTrue(EntityModelCatalog.parse(manifest(valid.id(), 255).replace(valid.source(), "pool")).listedSources().isEmpty());
    }
}
