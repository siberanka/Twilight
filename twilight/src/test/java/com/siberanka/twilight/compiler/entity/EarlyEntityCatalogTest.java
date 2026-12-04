/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler.entity;

import com.siberanka.twilight.integration.model.EntityModelCatalog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class EarlyEntityCatalogTest {
    @TempDir Path plugins;

    private static byte[] model() {
        BbFixture f = new BbFixture(16).texture(16, 16, 16);
        String c1 = f.cube(new double[]{-1, 0, -2}, new double[]{3, 8, 2}, 0, "");
        f.group(BbFixture.group("g-root", "root", new double[]{0, 10, 0}, BbFixture.quoted(c1)));
        return f.bytes();
    }

    private Path write(String provider, String folder, String name, byte[] bytes) throws IOException {
        Path file = plugins.resolve(provider).resolve(folder).resolve(name);
        Files.createDirectories(file.getParent());
        Files.write(file, bytes);
        return file;
    }

    private static EntityModelCatalog buildCatalog(String key, byte[] bytes) throws IOException {
        var output = EntityModels.build("", Map.of(key, bytes));
        return EntityModelCatalog.parse(EntityModelConverter.JSON.toJson(output.manifest()));
    }

    @Test void aModelOnDiskGetsTheIdentifierAndPropertiesTheBuildGives() throws IOException {
        write("BetterModel", "models", "bear.bbmodel", model());
        var early = EarlyEntityCatalog.read(plugins, provider -> true, EntityModelCatalog.EMPTY, 0, 1 << 20, 10_000_000_000L);
        assertEquals(1, early.converted());
        var built = buildCatalog("bettermodel/bear.bbmodel", model());
        assertEquals(built.models().keySet(), early.catalog().models().keySet());
        var id = built.models().keySet().iterator().next();
        assertEquals(built.byId(id).properties(), early.catalog().byId(id).properties());
        assertEquals(0, built.missingFrom(early.catalog(), early.catalog().models().keySet()));
    }

    @Test void modelsOfTheServedPackThatDidNotChangeAreNotConvertedAgain() throws IOException {
        Path file = write("ModelEngine", "blueprints", "dir/bear.bbmodel", model());
        var served = buildCatalog("modelengine/dir/bear.bbmodel", model());
        long since = Files.getLastModifiedTime(file).toMillis() + 1000;
        var early = EarlyEntityCatalog.read(plugins, provider -> true, served, since, 1 << 20, 10_000_000_000L);
        assertEquals(0, early.converted());
        assertEquals(1, early.skipped());
        assertSame(served, early.catalog());
    }

    @Test void aModelEditedAfterTheBuildIsConvertedAgainAndKeepsTheOthers() throws IOException {
        Path file = write("ModelEngine", "blueprints", "bear.bbmodel", model());
        write("ModelEngine", "blueprints", "fox.bbmodel", model());
        var served = buildCatalog("modelengine/bear.bbmodel", model());
        Files.setLastModifiedTime(file, FileTime.fromMillis(System.currentTimeMillis() + 60_000));
        var early = EarlyEntityCatalog.read(plugins, provider -> true, served, System.currentTimeMillis(), 1 << 20, 10_000_000_000L);
        assertEquals(2, early.converted(), "the edited bear and the unknown fox");
        assertTrue(early.catalog().models().keySet().containsAll(served.models().keySet()));
    }

    @Test void switchedOffProvidersLargeFilesAndAnExhaustedBudgetAreLeftOut() throws IOException {
        write("BetterModel", "models", "bear.bbmodel", model());
        assertEquals(0, EarlyEntityCatalog.read(plugins, provider -> !provider.equals("bettermodel"), EntityModelCatalog.EMPTY, 0, 1 << 20, 10_000_000_000L).converted());
        var large = EarlyEntityCatalog.read(plugins, provider -> true, EntityModelCatalog.EMPTY, 0, 10, 10_000_000_000L);
        assertEquals(0, large.converted());
        assertEquals(1, large.unfinished());
        var slow = EarlyEntityCatalog.read(plugins, provider -> true, EntityModelCatalog.EMPTY, 0, 1 << 20, -1);
        assertEquals(0, slow.converted());
        assertEquals(1, slow.unfinished());
    }

    @Test void foldersThatAreNotModelFoldersAreIgnored() throws IOException {
        write("BetterModel", "other", "bear.bbmodel", model());
        write("SomethingElse", "models", "bear.bbmodel", model());
        assertEquals(0, EarlyEntityCatalog.read(plugins, provider -> true, EntityModelCatalog.EMPTY, 0, 1 << 20, 10_000_000_000L).converted());
    }
}
