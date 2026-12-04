package com.siberanka.twilight.proxy;

import com.siberanka.twilight.integration.model.EntityModelCatalog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ModelPoolTest {
    static EntityModelCatalog.Model model(String id, int bones) {
        var props = new java.util.ArrayList<EntityModelCatalog.Prop>();
        props.add(new EntityModelCatalog.Prop("twilight:a0", false, 0, 1_000_000, 0));
        for (int i = 0; i < bones; i++) props.add(new EntityModelCatalog.Prop("twilight:b" + i, false, 0, 2_147_483_647, 7));
        props.add(new EntityModelCatalog.Prop("twilight:hx", true, -90, 90, 0));
        return new EntityModelCatalog.Model(id, "modelengine/bear.bbmodel", "bear", "bear", props, List.of(), List.of());
    }

    static EntityModelCatalog catalog(EntityModelCatalog.Model... models) throws IOException {
        return EntityModelCatalog.parse(ModelPool.json(List.of(models)));
    }

    @Test
    void sameIdAndLayoutOnTwoServersIsOneDefinition() throws IOException {
        var merged = ModelPool.merge(Map.of("sky", catalog(model("twilight:m_aaaaaaaaaa", 1)), "surv", catalog(model("twilight:m_aaaaaaaaaa", 1))));
        assertEquals(1, merged.catalog().models().size());
        assertTrue(merged.conflicts().isEmpty());
        assertEquals(java.util.Set.of("twilight:m_aaaaaaaaaa"), merged.byServer().get("sky"));
        assertEquals(java.util.Set.of("twilight:m_aaaaaaaaaa"), merged.byServer().get("surv"));
    }

    @Test
    void differentBlueprintsUnderOneIdNeverShareADefinition() throws IOException {
        var merged = ModelPool.merge(Map.of("sky", catalog(model("twilight:m_bbbbbbbbbb", 1), model("twilight:m_cccccccccc", 1)),
                "surv", catalog(model("twilight:m_bbbbbbbbbb", 3))));
        assertEquals(List.of("twilight:m_bbbbbbbbbb"), merged.conflicts());
        assertFalse(merged.catalog().models().containsKey("twilight:m_bbbbbbbbbb"), "both servers keep display mode for it");
        assertTrue(merged.catalog().models().containsKey("twilight:m_cccccccccc"));
        assertEquals(java.util.Set.of("twilight:m_cccccccccc"), merged.byServer().get("sky"));
        assertTrue(merged.byServer().get("surv").isEmpty());
    }

    @Test
    void perServerIdsAgreeWithTheBoundedPool() {
        var models = java.util.stream.IntStream.range(0, 4096)
                .mapToObj(index -> model("twilight:m_a" + index, 1)).toList();
        var first = EntityModelCatalog.definitions(models);
        var second = EntityModelCatalog.definitions(List.of(model("twilight:m_z", 1)));
        var merged = ModelPool.merge(Map.of("first", first, "second", second));
        assertEquals(4096, merged.catalog().models().size());
        assertEquals(merged.catalog().models().keySet(), merged.byServer().get("first"));
        assertTrue(merged.byServer().get("second").isEmpty());
    }

    @Test
    void signatureIsStableAndFollowsIdsAndLayout() throws IOException {
        var a = ModelPool.merge(Map.of("x", catalog(model("twilight:m_1111111111", 2), model("twilight:m_2222222222", 1))));
        var reordered = ModelPool.merge(Map.of("y", catalog(model("twilight:m_2222222222", 1), model("twilight:m_1111111111", 2))));
        assertEquals(a.signature(), reordered.signature(), "server names and order do not matter");
        var changed = ModelPool.merge(Map.of("x", catalog(model("twilight:m_1111111111", 3), model("twilight:m_2222222222", 1))));
        assertNotEquals(a.signature(), changed.signature());
        var fewer = ModelPool.merge(Map.of("x", catalog(model("twilight:m_1111111111", 2))));
        assertNotEquals(a.signature(), fewer.signature());
        assertEquals(ModelPool.signatureOf(EntityModelCatalog.EMPTY), ModelPool.merge(Map.of()).signature());
    }

    @Test
    void persistedPoolRoundTripsAndRewritesOnlyOnChange(@TempDir Path dir) throws IOException {
        Path file = dir.resolve(ModelPool.FILE);
        var merged = ModelPool.merge(Map.of("x", catalog(model("twilight:m_1111111111", 2))));
        assertTrue(ModelPool.write(file, merged.catalog()));
        assertFalse(ModelPool.write(file, merged.catalog()), "unchanged pool is not rewritten");
        var read = ModelPool.read(file);
        assertTrue(read.listedSources().isEmpty());
        assertEquals(merged.signature(), ModelPool.signatureOf(read), "a restart registers what the last run registered");
        var model = read.byId("twilight:m_1111111111");
        assertEquals(4, model.properties().size());
        assertTrue(model.properties().get(3).decimal());
        assertEquals(-90, model.properties().get(3).min());
        assertTrue(ModelPool.write(file, ModelPool.merge(Map.of("x", catalog(model("twilight:m_1111111111", 5)))).catalog()));
    }

    @Test
    void readyIdsRequireTheLayoutRegisteredWithGeyser() throws IOException {
        String id = "twilight:m_1111111111";
        var registered = catalog(model(id, 1));
        assertEquals(java.util.Set.of(id), ProxyModels.compatibleIds(registered, registered, java.util.Set.of(id)));
        assertTrue(ProxyModels.compatibleIds(catalog(model(id, 2)), registered, java.util.Set.of(id)).isEmpty());
        assertTrue(ProxyModels.compatibleIds(registered, registered, java.util.Set.of()).isEmpty());
    }

    @Test
    void unreadablePoolIsEmptyNotAnError(@TempDir Path dir) throws IOException {
        Path file = dir.resolve(ModelPool.FILE);
        assertTrue(ModelPool.read(file).isEmpty());
        Files.writeString(file, "{ not json");
        assertTrue(ModelPool.read(file).isEmpty());
        Files.writeString(file, "{\"models\":[{\"id\":\"BAD ID\",\"source\":\"x\",\"mode\":\"entity\",\"properties\":[],\"animations\":[],\"bones\":[]}]}");
        assertTrue(ModelPool.read(file).isEmpty(), "invalid ids are left out");
    }

    @Test
    void writesUsePrivateTemporaryFilesAndLeaveNoTemporaryFileBehind(@TempDir Path dir) throws IOException {
        Path file = dir.resolve(ModelPool.FILE);
        Path existing = dir.resolve(ModelPool.FILE + ".tmp");
        Files.writeString(existing, "existing file");
        assertTrue(ModelPool.write(file, catalog(model("twilight:m_1111111111", 2))));
        assertEquals("existing file", Files.readString(existing));
        assertFalse(ModelPool.read(file).isEmpty());
        try (var contents = Files.list(dir)) {
            assertEquals(2, contents.count());
        }
    }

    @Test
    void restartRuleOnlyAppliesOnceGeyserHasRegistered() throws IOException {
        var registered = ModelPool.merge(Map.of("x", catalog(model("twilight:m_1111111111", 2))));
        var same = ModelPool.merge(Map.of("x", catalog(model("twilight:m_1111111111", 2))));
        var newer = ModelPool.merge(Map.of("x", catalog(model("twilight:m_1111111111", 2), model("twilight:m_3333333333", 1))));
        assertFalse(ModelPool.restartNeeded(registered.signature(), same, true));
        assertTrue(ModelPool.restartNeeded(registered.signature(), newer, true), "a new model after Geyser started needs a restart");
        assertFalse(ModelPool.restartNeeded(registered.signature(), newer, false), "before Geyser asks, the next read has it");
    }
}
