/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ModelFramesTest {
    @Test void catalogAcceptsOnlyModelIdentifiersAndRepresentablePropertyLayouts() throws IOException {
        assertFalse(EntityModelCatalog.parse(MANIFEST).isEmpty());
        assertTrue(EntityModelCatalog.parse(MANIFEST.replace("twilight:m_abc", "other:entity")).isEmpty());
        assertTrue(EntityModelCatalog.parse(MANIFEST.replace("-180", "-1e100")).isEmpty());
        assertTrue(EntityModelCatalog.parse(MANIFEST.replace("16777215", "0.5")).isEmpty());
        assertTrue(EntityModelCatalog.parse(MANIFEST.replace("twilight:hx", "twilight:hy")).isEmpty());
        assertTrue(EntityModelCatalog.parse(MANIFEST.replace("\"parent\":0", "\"parent\":4")).isEmpty());
    }

    /** A converted model as the manifest lists it: root (bit 0), arm below it (bit 1), hidden fish (bit 2, hidden at rest), seat. */
    static final String MANIFEST = "{\"version\":1,\"models\":[{\"id\":\"twilight:m_abc\",\"source\":\"modelengine/Bear_Black.bbmodel\",\"name\":\"bear\","
            + "\"mode\":\"entity\",\"properties\":["
            + "{\"name\":\"twilight:a0\",\"type\":\"int\",\"min\":0,\"max\":16777215,\"default\":0},"
            + "{\"name\":\"twilight:b0\",\"type\":\"int\",\"min\":0,\"max\":16777215,\"default\":3},"
            + "{\"name\":\"twilight:t0\",\"type\":\"int\",\"min\":0,\"max\":16777215,\"default\":0},"
            + "{\"name\":\"twilight:tint\",\"type\":\"int\",\"min\":0,\"max\":16777215,\"default\":0},"
            + "{\"name\":\"twilight:hx\",\"type\":\"float\",\"min\":-180,\"max\":180,\"default\":0},"
            + "{\"name\":\"twilight:hy\",\"type\":\"float\",\"min\":-180,\"max\":180,\"default\":0}],"
            + "\"animations\":[{\"name\":\"idle\",\"index\":0,\"property\":\"twilight:a0\",\"bit\":0,\"loop\":true,\"length\":2},"
            + "{\"name\":\"walk\",\"index\":1,\"property\":\"twilight:a0\",\"bit\":1,\"loop\":true,\"length\":1},"
            + "{\"name\":\"bad\",\"dropped\":\"expression\"}],"
            + "\"bones\":["
            + "{\"name\":\"root\",\"bone\":\"root\",\"parent\":-1,\"kind\":\"normal\",\"bit\":0,\"visible\":true,\"bits\":[0,1,2]},"
            + "{\"name\":\"h_head\",\"bone\":\"h_head\",\"parent\":0,\"kind\":\"head\",\"bit\":1,\"visible\":true,\"bits\":[1]},"
            + "{\"name\":\"fish\",\"bone\":\"fish\",\"parent\":0,\"kind\":\"normal\",\"bit\":2,\"visible\":false,\"bits\":[2]},"
            + "{\"name\":\"p_seat\",\"bone\":\"p_seat\",\"parent\":0,\"kind\":\"mount\",\"bit\":-1,\"visible\":true,\"bits\":[],\"pivot\":[0,10,0]}]}]}";

    private static EntityModelCatalog.Model model() throws IOException {
        return EntityModelCatalog.parse(MANIFEST).byId("twilight:m_abc");
    }

    private record Fake(List<String> animations, Map<String, Boolean> visible, Map<String, Integer> tint, boolean hurt, float headYaw,
                        float headPitch, float scale) implements ModelSnapshot {
        @Override public String provider() { return "modelengine"; }
        @Override public String key() { return "bear_black"; }
        @Override public float hitboxWidth() { return 1.5f; }
        @Override public float hitboxHeight() { return 2f; }
        @Override public Boolean visible(String id) { return visible.get(id); }
        @Override public int tint(String id) { return tint.getOrDefault(id, -1); }
        @Override public float bodyYaw() { return 0f; }
        @Override public java.util.Set<Integer> boneIds() { return java.util.Set.of(); }
        @Override public java.util.UUID carrierUuid() { return java.util.UUID.nameUUIDFromBytes(new byte[]{1}); }
        @Override public int carrierId() { return 7; }
        @Override public String unsupported() { return null; }
    }

    private static Fake fake() {
        return new Fake(List.of(), Map.of(), Map.of(), false, 0f, 0f, 1f);
    }

    @Test
    void catalogKeysByFileNameAndStripsTags() throws IOException {
        var catalog = EntityModelCatalog.parse(MANIFEST);
        assertEquals(1, catalog.byKey("Bear_Black").size());
        assertEquals("head", catalog.byId("twilight:m_abc").bones().get(1).id());
        assertEquals("seat", EntityModelCatalog.boneId("p_seat"));
        assertEquals("arm", EntityModelCatalog.boneId("h[yaw=1]_arm"));
        assertEquals(2, catalog.byId("twilight:m_abc").animations().size(), "dropped animations are not listed");
    }

    @Test
    void manifestWithoutEntityModelsOrWithBadIdsIsIgnored() throws IOException {
        assertTrue(EntityModelCatalog.parse("{\"models\":[{\"id\":\"x\",\"mode\":\"display\"}]}").isEmpty());
        assertTrue(EntityModelCatalog.parse(MANIFEST.replace("twilight:m_abc", "BAD ID")).isEmpty());
        assertThrows(IOException.class, () -> EntityModelCatalog.parse("{"));
    }

    @Test
    void restFrameUsesTheBlueprintDefaultsIncludingBonesHiddenAtRest() throws IOException {
        var v = ModelFrames.rest(model()).values();
        assertEquals(3, v.get("twilight:b0"), "root and head shown, fish hidden");
        assertEquals(0.0f, v.get("twilight:hx"));
    }

    @Test
    void animationsSetTheirBits() throws IOException {
        var frame = ModelFrames.map(model(), new Fake(List.of("Walk", "unknown"), Map.of(), Map.of(), false, 0, 0, 1));
        assertEquals(2, frame.values().get("twilight:a0"));
        frame = ModelFrames.map(model(), new Fake(List.of("idle", "walk"), Map.of(), Map.of(), false, 0, 0, 1));
        assertEquals(3, frame.values().get("twilight:a0"));
    }

    @Test
    void runtimeVisibilityOverridesTheBlueprintAndHidingAParentHidesItsChildren() throws IOException {
        var frame = ModelFrames.map(model(), new Fake(List.of(), Map.of("fish", true, "head", false), Map.of(), false, 0, 0, 1));
        assertEquals(0b101, frame.values().get("twilight:b0"));
        frame = ModelFrames.map(model(), new Fake(List.of(), Map.of("root", false), Map.of(), false, 0, 0, 1));
        assertEquals(0, frame.values().get("twilight:b0"));
    }

    @Test
    void tintUsesTheMostCommonBoneColourAndHurtFlashesRed() throws IOException {
        var frame = ModelFrames.map(model(), new Fake(List.of(), Map.of(), Map.of("head", 0x00FF00, "root", 0x00FF00, "fish", 0x0000FF), false, 0, 0, 1));
        assertEquals(0b011, frame.values().get("twilight:t0"));
        int tint = frame.values().get("twilight:tint").intValue();
        assertEquals(0, (tint >> 18) & 63);
        assertEquals(63, (tint >> 12) & 63);
        assertEquals(ModelFrames.TINT_ALPHA, tint & 63);
        frame = ModelFrames.map(model(), new Fake(List.of(), Map.of(), Map.of("head", 0x00FF00), true, 0, 0, 1));
        assertEquals(0b111, frame.values().get("twilight:t0"), "damage flash covers every drawn bone");
        assertEquals(63, (frame.values().get("twilight:tint").intValue() >> 18) & 63);
        assertEquals(0, ModelFrames.map(model(), fake()).values().get("twilight:tint"), "no tint without bone colours");
    }

    @Test
    void headAnglesAreRelativeAndClamped() throws IOException {
        var frame = ModelFrames.map(model(), new Fake(List.of(), Map.of(), Map.of(), false, 400f, -30f, 2f));
        assertEquals(180f, frame.values().get("twilight:hy"));
        assertEquals(-30f, frame.values().get("twilight:hx"));
        assertEquals(2f, frame.scale());
        assertEquals(1.5f, frame.width());
        assertEquals(-170f, ModelFrames.wrap(190f));
        assertEquals(170f, ModelFrames.wrap(-190f));
    }

    @Test
    void framesDiffToTheChangedPropertiesOnly() throws IOException {
        ModelFrame a = ModelFrames.map(model(), fake());
        ModelFrame b = ModelFrames.map(model(), new Fake(List.of("idle"), Map.of(), Map.of(), false, 10f, 0, 1));
        var diff = b.changes(a);
        assertEquals(Map.of("twilight:a0", 1, "twilight:hy", 10f), diff);
        assertTrue(a.changes(a).isEmpty());
        assertEquals(a.values().size(), a.changes(null).size(), "first frame sends everything");
        assertTrue(a.sameBody(b));
        assertFalse(a.sameBody(ModelFrames.map(model(), new Fake(List.of(), Map.of(), Map.of(), false, 0, 0, 3))));
    }

    /** A public interface implemented by a hidden class, like the model plugins' internals. */
    public interface Api { String name(); boolean ready(); }

    private static final class Impl implements Api {
        @Override public String name() { return "x"; }
        @Override public boolean ready() { return true; }
    }

    @Test
    void reflectionFindsMethodsOnPublicTypesAndSurvivesMissingOnes() {
        assertEquals("x", Reflect.call(new Impl(), "name"));
        assertTrue(Reflect.bool(Reflect.call(new Impl(), "ready")));
        assertNull(Reflect.call(new Impl(), "missing"));
        assertNull(Reflect.call(null, "name"));
        assertEquals(2.5f, Reflect.number(2.5, 0f));
    }

    /** BetterModel reports a bone only when it hides it at run time: absent means the blueprint's flag, FALSE hides it. */
    @Test
    void betterModelStyleVisibilityKeepsBlueprintHiddenBonesHiddenAndHidesTheRest() throws IOException {
        var shownByDefault = ModelFrames.map(model(), fake());
        assertEquals(3, shownByDefault.values().get("twilight:b0"), "no report: blueprint flags, the fish stays hidden");
        var headHidden = ModelFrames.map(model(), new Fake(List.of(), Map.of("head", false), Map.of(), false, 0f, 0f, 1f));
        assertEquals(1, headHidden.values().get("twilight:b0"), "only the root is left");
    }

    @Test
    void aProvidersOwnConversionWinsWhenBothHaveTheSameModelName() throws IOException {
        String twin = MANIFEST.replace("twilight:m_abc", "twilight:m_def").replace("modelengine/Bear_Black", "bettermodel/Bear_Black");
        var both = EntityModelCatalog.parse(MANIFEST.substring(0, MANIFEST.length() - 2) + "," + twin.substring(twin.indexOf("{\"id\"")));
        assertEquals(2, both.byKey("bear_black").size());
        assertEquals("twilight:m_def", EntityModelRuntime.preferred(both.byKey("bear_black"), "bettermodel", id -> true).id());
        assertEquals("twilight:m_abc", EntityModelRuntime.preferred(both.byKey("bear_black"), "modelengine", id -> true).id());
        assertNull(EntityModelRuntime.preferred(both.byKey("bear_black"), "bettermodel", id -> id.equals("twilight:m_abc")));
        assertNull(EntityModelRuntime.preferred(both.byKey("bear_black"), "bettermodel", id -> false));
    }

    @Test
    void sameProviderAndBasenameInTwoFoldersKeepsDisplayMode() throws IOException {
        String twin = MANIFEST.replace("twilight:m_abc", "twilight:m_def").replace("modelengine/Bear_Black", "modelengine/other/Bear_Black");
        var both = EntityModelCatalog.parse(MANIFEST.substring(0, MANIFEST.length() - 2) + "," + twin.substring(twin.indexOf("{\"id\"")));
        assertEquals(2, both.byKey("bear_black").size());
        assertNull(EntityModelRuntime.preferred(both.byKey("bear_black"), "modelengine", id -> true));
        assertNull(EntityModelRuntime.preferred(both.byKey("bear_black"), "modelengine", id -> id.equals("twilight:m_abc")));
    }

    @Test
    void aProxyThatNeverSaidItShowsModelsKeepsEveryModelInDisplayMode() throws IOException {
        // twilight-proxy with bedrock.entity-models: false never sends its ready ids, so no model is "defined" for the sink.
        var catalog = EntityModelCatalog.parse(MANIFEST);
        var sink = new ProxyModelSink(catalog, body -> true, () -> 1_000_000L);
        assertNull(EntityModelRuntime.preferred(catalog.byKey("bear_black"), "modelengine", sink::has), "no definition: display mode");
        sink.ready(new com.siberanka.twilight.protocol.PackChannel.ModelReady(1, true, java.util.List.of("twilight:m_abc")));
        assertNotNull(EntityModelRuntime.preferred(catalog.byKey("bear_black"), "modelengine", sink::has), "a proxy that opts in shows it");
    }

    @Test
    void aProxyBackendCanPublishItsFirstModelWithoutRecreatingTheSink() throws IOException {
        var sink = new ProxyModelSink(EntityModelCatalog.EMPTY, body -> true, () -> 1_000_000L);
        assertTrue(sink.catalog().isEmpty());
        sink.published(EntityModelCatalog.parse(MANIFEST));
        assertNull(EntityModelRuntime.preferred(sink.catalog().byKey("bear_black"), "modelengine", sink::has));
        sink.ready(new com.siberanka.twilight.protocol.PackChannel.ModelReady(1, true, java.util.List.of("twilight:m_abc")));
        assertNotNull(EntityModelRuntime.preferred(sink.catalog().byKey("bear_black"), "modelengine", sink::has));
        sink.published(EntityModelCatalog.EMPTY);
        assertNull(EntityModelRuntime.preferred(sink.catalog().byKey("bear_black"), "modelengine", sink::has));
    }

    public interface Registry { String remove(String name); String remove(Integer id); }

    private static final class Registries implements Registry {
        @Override public String remove(String name) { return "name"; }
        @Override public String remove(Integer id) { return "id"; }
    }

    @Test
    void reflectionPicksTheOverloadThatTakesTheArgument() {
        assertEquals("id", Reflect.call(new Registries(), "remove", 5));
        assertEquals("name", Reflect.call(new Registries(), "remove", "x"));
        assertNull(Reflect.call(new Registries(), "remove", 2.5));
    }
}
