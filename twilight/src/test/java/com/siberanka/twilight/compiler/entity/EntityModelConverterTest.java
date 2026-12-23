/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler.entity;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class EntityModelConverterTest {
    private static JsonObject file(EntityModelConverter.Result r, String suffix) {
        return r.files().entrySet().stream().filter(e -> e.getKey().endsWith(suffix)).findFirst()
                .map(e -> JsonParser.parseString(new String(e.getValue(), StandardCharsets.UTF_8)).getAsJsonObject()).orElseThrow();
    }

    private static JsonObject bone(JsonObject geometry, String name) {
        for (var b : geometry.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones")) {
            if (b.getAsJsonObject().get("name").getAsString().equals(name)) return b.getAsJsonObject();
        }
        throw new AssertionError("no bone " + name);
    }

    /** root (origin 0,10,0) holds a cube and the child group arm (origin 4,12,0) with its own cube. */
    private static BbFixture simple() {
        BbFixture f = new BbFixture(16).texture(16, 16, 16);
        String c1 = f.cube(new double[]{-1, 0, -2}, new double[]{3, 8, 2}, 0, "");
        String c2 = f.cube(new double[]{4, 8, -1}, new double[]{6, 14, 1}, 0, "\"inflate\":0.5");
        f.group(BbFixture.group("g-root", "root", new double[]{0, 10, 0},
                BbFixture.quoted(c1) + "," + BbFixture.group("g-arm", "Arm Left", new double[]{4, 12, 0}, BbFixture.quoted(c2))));
        return f;
    }

    private static EntityModelConverter.Result convert(BbFixture f) {
        return EntityModelConverter.convert("", "modelengine/test.bbmodel", f.bytes());
    }

    @Test
    void contentFingerprintIsStableAndChangesWhenGeometryChanges() {
        byte[] source = simple().bytes();
        byte[] different = new String(source, StandardCharsets.UTF_8)
                .replace("0.5", "0.75").getBytes(StandardCharsets.UTF_8);
        var original = EntityModelConverter.convert("", "modelengine/test.bbmodel", source);
        var changed = EntityModelConverter.convert("", "modelengine/test.bbmodel", different);
        assertTrue(original.entity(), original.reason());
        assertTrue(changed.entity(), changed.reason());
        assertEquals(original.id(), EntityModelConverter.convert("", "modelengine/test.bbmodel", source).id());
        assertNotEquals(original.id(), changed.id());
        assertTrue(original.id().matches("twilight:m_[0-9a-f]{32}"));
    }

    @Test
    void registrationFollowsThePublishedBuildWhenAModelChangesOrBecomesCorrupt(@TempDir java.nio.file.Path dir) throws Exception {
        String key = "modelengine/test.bbmodel";
        byte[] original = simple().bytes();
        byte[] changed = new String(original, StandardCharsets.UTF_8).replace("0.5", "0.75").getBytes(StandardCharsets.UTF_8);
        var before = EntityModels.build("", Map.of(key, original));
        var after = EntityModels.build("", Map.of(key, changed));
        var corrupt = EntityModels.build("", Map.of(key, new byte[]{1}));
        var registered = published(dir.resolve("startup.zip"), before);
        var served = published(dir.resolve("next.zip"), after);
        var failed = published(dir.resolve("corrupt.zip"), corrupt);
        var old = registered.byKey("test").getFirst();
        assertTrue(registered.supports(old));
        assertFalse(served.supports(old));
        assertEquals(1, served.missingFrom(registered, registered.models().keySet()));
        assertFalse(failed.supports(old));
        assertEquals(java.util.Set.of(key), failed.listedSources());
        assertTrue(published(dir.resolve("deleted.zip"), EntityModels.build("", Map.of())).listedSources().isEmpty());
    }

    private static com.siberanka.twilight.integration.model.EntityModelCatalog published(java.nio.file.Path path,
            EntityModels.Output output) throws java.io.IOException {
        try (var zip = new java.util.zip.ZipOutputStream(java.nio.file.Files.newOutputStream(path))) {
            for (var file : output.files().entrySet()) {
                zip.putNextEntry(new java.util.zip.ZipEntry(file.getKey()));
                zip.write(file.getValue());
                zip.closeEntry();
            }
        }
        return com.siberanka.twilight.integration.model.EntityModelCatalog.read(path);
    }

    @Test
    void bonesHiddenInTheBlueprintStartHiddenAndSeatsAreMetadata() {
        BbFixture f = new BbFixture(16).texture(16, 16, 16);
        String c1 = f.cube(new double[]{-1, 0, -2}, new double[]{3, 8, 2}, 0, "");
        String c2 = f.cube(new double[]{4, 8, -1}, new double[]{6, 14, 1}, 0, "");
        String hidden = BbFixture.group("g-fish", "h_fish", new double[]{4, 12, 0}, BbFixture.quoted(c2))
                .replace("\"children\"", "\"visibility\":false,\"children\"");
        f.group(BbFixture.group("g-root", "root", new double[]{0, 10, 0}, BbFixture.quoted(c1) + "," + hidden + ","
                + BbFixture.group("g-seat", "p_seat", new double[]{0, 20, 0}, "")));
        EntityModelConverter.Result me = convert(f);
        assertTrue(me.entity(), me.reason());
        for (var p : me.manifest().getAsJsonArray("properties")) {
            if (p.getAsJsonObject().get("name").getAsString().equals("twilight:b0")) assertEquals(3, p.getAsJsonObject().get("default").getAsInt(), "ModelEngine ignores the Blockbench eye icon");
        }
        EntityModelConverter.Result r = EntityModelConverter.convert("", "bettermodel/test.bbmodel", f.bytes());
        assertTrue(r.entity(), r.reason());
        var props = r.manifest().getAsJsonArray("properties");
        int def = -1;
        for (var p : props) if (p.getAsJsonObject().get("name").getAsString().equals("twilight:b0")) def = p.getAsJsonObject().get("default").getAsInt();
        assertEquals(1, def, "BetterModel: only the root bit is set; h_fish starts hidden");
        for (var b : r.manifest().getAsJsonArray("bones")) {
            String name = b.getAsJsonObject().get("name").getAsString();
            if (name.equals("h_fish")) assertFalse(b.getAsJsonObject().get("visible").getAsBoolean());
            if (name.equals("p_seat")) assertEquals("mount", b.getAsJsonObject().get("kind").getAsString());
        }
    }

    @Test
    void hierarchyPivotsAndCubesFollowBlockbenchsBedrockExport() {
        EntityModelConverter.Result r = convert(simple());
        assertTrue(r.entity(), r.reason());
        JsonObject geometry = file(r, ".geo.json");
        JsonObject root = bone(geometry, "root"), arm = bone(geometry, "arm_left");
        assertEquals("twilight_model", root.get("parent").getAsString());
        assertEquals("root", arm.get("parent").getAsString());
        assertEquals("[0.0,10.0,0.0]", root.getAsJsonArray("pivot").toString());
        assertEquals("[-4.0,12.0,0.0]", arm.getAsJsonArray("pivot").toString(), "pivot x is mirrored");
        JsonObject cube = root.getAsJsonArray("cubes").get(0).getAsJsonObject();
        assertEquals("[-3.0,0.0,-2.0]", cube.getAsJsonArray("origin").toString(), "origin x = -(to x)");
        assertEquals("[4.0,8.0,4.0]", cube.getAsJsonArray("size").toString());
        assertEquals(0.5, arm.getAsJsonArray("cubes").get(0).getAsJsonObject().get("inflate").getAsDouble());
        JsonObject description = geometry.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonObject("description");
        assertEquals(16, description.get("texture_width").getAsInt());
        assertTrue(r.id().startsWith("twilight:m_") && r.id().length() == "twilight:m_".length() + 32);
    }

    @Test
    void wholeModelTurnsAroundItsOriginWhileRootsKeepTheirPivots() {
        BbFixture f = new BbFixture(16).texture(16, 16, 16);
        String cube = f.cube(new double[]{0, 0, 0}, new double[]{2, 2, 2}, 0, "");
        f.group(BbFixture.group("g", "body", new double[]{0, 0, 2.25}, BbFixture.quoted(cube)));
        EntityModelConverter.Result r = convert(f);
        assertTrue(r.entity(), r.reason());
        JsonObject geometry = file(r, ".geo.json");
        JsonObject turn = geometry.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject()
                .getAsJsonArray("bones").get(0).getAsJsonObject();
        assertEquals("twilight_model", turn.get("name").getAsString());
        assertEquals("[0.0,0.0,0.0]", turn.getAsJsonArray("pivot").toString());
        assertFalse(turn.has("parent"));
        assertFalse(turn.has("cubes"));
        JsonObject body = bone(geometry, "body");
        assertEquals("twilight_model", body.get("parent").getAsString());
        assertEquals("[0.0,0.0,2.25]", body.getAsJsonArray("pivot").toString());
        JsonObject animations = file(r, ".animation.json").getAsJsonObject("animations");
        String manual = animations.keySet().stream().filter(k -> k.endsWith(".manual")).findFirst().orElseThrow();
        JsonObject bones = animations.getAsJsonObject(manual).getAsJsonObject("bones");
        assertEquals(Set.of("twilight_model"), bones.keySet());
        assertEquals(JsonParser.parseString("[\"q.property('twilight:mrx')\",\"q.property('twilight:mry')\",\"q.property('twilight:mrz')\"]"),
                bones.getAsJsonObject("twilight_model").getAsJsonArray("rotation"));
        JsonArray manifestBones = r.manifest().getAsJsonArray("bones");
        assertEquals(1, manifestBones.size());
        assertEquals(-1, manifestBones.get(0).getAsJsonObject().get("parent").getAsInt());
    }

    @Test
    void aBlueprintBoneCannotTakeTheTurningBonesName() {
        BbFixture f = new BbFixture(16).texture(16, 16, 16);
        String cube = f.cube(new double[]{0, 0, 0}, new double[]{2, 2, 2}, 0, "");
        f.group(BbFixture.group("g", "twilight_model", new double[]{0, 0, 0}, BbFixture.quoted(cube)));
        EntityModelConverter.Result r = convert(f);
        assertTrue(r.entity(), r.reason());
        assertEquals("twilight_model", bone(file(r, ".geo.json"), "twilight_model_2").get("parent").getAsString());
    }

    @Test
    void inverseKinematicsKeepsBetterModelInDisplayMode() {
        BbFixture f = simple();
        JsonObject target = JsonParser.parseString("{\"type\":\"null_object\",\"ik_target\":\"g-arm\"}").getAsJsonObject();
        f.json().getAsJsonArray("elements").add(target);
        EntityModelConverter.Result better = EntityModelConverter.convert("", "bettermodel/test.bbmodel", f.bytes());
        assertFalse(better.entity());
        assertEquals("inverse-kinematics", better.reason());
        EntityModelConverter.Result engine = EntityModelConverter.convert("", "modelengine/test.bbmodel", f.bytes());
        assertTrue(engine.entity(), engine.reason());
        target.addProperty("ik_target", "");
        EntityModelConverter.Result empty = EntityModelConverter.convert("", "bettermodel/test.bbmodel", f.bytes());
        assertTrue(empty.entity(), empty.reason());
    }

    @Test
    void cubeRotationUsesNegatedXAndYAroundTheElementOrigin() {
        BbFixture f = new BbFixture(16).texture(16, 16, 16);
        String c = f.cube(new double[]{0, 0, 0}, new double[]{2, 2, 2}, 0, "\"rotation\":[10,20,30],\"origin\":[1,2,3]");
        f.group(BbFixture.group("g", "b", new double[]{0, 0, 0}, BbFixture.quoted(c)));
        JsonObject cube = bone(file(convert(f), ".geo.json"), "b").getAsJsonArray("cubes").get(0).getAsJsonObject();
        assertEquals("[-10.0,-20.0,30.0]", cube.getAsJsonArray("rotation").toString());
        assertEquals("[-1.0,2.0,3.0]", cube.getAsJsonArray("pivot").toString());
    }

    @Test
    void perFaceUvIsScaledToTheTextureAndEastWestAreSwapped() {
        // Texture 32 px wide with a 16 px UV space: factor 2.
        BbFixture f = new BbFixture(16).texture(32, 32, 16);
        String c = f.cube(new double[]{0, 0, 0}, new double[]{2, 2, 2}, 0, "");
        f.group(BbFixture.group("g", "b", new double[]{0, 0, 0}, BbFixture.quoted(c)));
        JsonObject faces = bone(file(convert(f), ".geo.json"), "b").getAsJsonArray("cubes").get(0).getAsJsonObject().getAsJsonObject("uv");
        // The fixture gives north uv [0,0,2,3] and east uv [2,1,4,4]; east becomes Bedrock's west.
        assertEquals("[0.0,0.0]", faces.getAsJsonObject("north").getAsJsonArray("uv").toString());
        assertEquals("[4.0,6.0]", faces.getAsJsonObject("north").getAsJsonArray("uv_size").toString());
        assertEquals("[4.0,2.0]", faces.getAsJsonObject("west").getAsJsonArray("uv").toString());
        assertEquals("[4.0,6.0]", faces.getAsJsonObject("west").getAsJsonArray("uv_size").toString());
        assertEquals(6, faces.size());
    }

    @Test
    void boxUvBuildsTheStandardLayoutAndMirrorSwapsSides() {
        BbFixture f = new BbFixture(64).texture(64, 64, 64);
        String plain = f.cube(new double[]{0, 0, 0}, new double[]{4, 6, 2}, 0, "\"box_uv\":true,\"uv_offset\":[10,20]");
        String mirrored = f.cube(new double[]{0, 0, 0}, new double[]{4, 6, 2}, 0, "\"box_uv\":true,\"mirror_uv\":true,\"uv_offset\":[10,20]");
        f.group(BbFixture.group("g1", "p", new double[]{0, 0, 0}, BbFixture.quoted(plain)));
        f.group(BbFixture.group("g2", "m", new double[]{0, 0, 0}, BbFixture.quoted(mirrored)));
        JsonObject geometry = file(convert(f), ".geo.json");
        JsonObject a = bone(geometry, "p").getAsJsonArray("cubes").get(0).getAsJsonObject().getAsJsonObject("uv");
        JsonObject m = bone(geometry, "m").getAsJsonArray("cubes").get(0).getAsJsonObject().getAsJsonObject("uv");
        // north: [u+d, v+d] size [w, h] with d=2, w=4, h=6
        assertEquals("[12.0,22.0]", a.getAsJsonObject("north").getAsJsonArray("uv").toString());
        assertEquals("[4.0,6.0]", a.getAsJsonObject("north").getAsJsonArray("uv_size").toString());
        assertEquals("[16.0,22.0]", m.getAsJsonObject("north").getAsJsonArray("uv").toString(), "mirrored: starts at the right edge");
        assertEquals("[-4.0,6.0]", m.getAsJsonObject("north").getAsJsonArray("uv_size").toString());
        assertNotEquals(a.getAsJsonObject("east").toString(), m.getAsJsonObject("east").toString());
    }

    @Test
    void severalTexturesShareOneAtlasStackedVertically() {
        BbFixture f = new BbFixture(16).texture(16, 16, 16).texture(8, 8, 8);
        String a = f.cube(new double[]{0, 0, 0}, new double[]{1, 1, 1}, 0, "");
        String b = f.cube(new double[]{2, 0, 0}, new double[]{3, 1, 1}, 1, "");
        f.group(BbFixture.group("g", "b", new double[]{0, 0, 0}, BbFixture.quoted(a) + "," + BbFixture.quoted(b)));
        EntityModelConverter.Result r = convert(f);
        JsonObject description = file(r, ".geo.json").getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonObject("description");
        assertEquals(16, description.get("texture_width").getAsInt());
        assertEquals(24, description.get("texture_height").getAsInt());
        JsonObject second = bone(file(r, ".geo.json"), "b").getAsJsonArray("cubes").get(1).getAsJsonObject().getAsJsonObject("uv");
        assertEquals("[0.0,16.0]", second.getAsJsonObject("north").getAsJsonArray("uv").toString(), "second texture starts below the first");
    }

    @Test
    void newStyleProjectsWithAGroupsListAreRead() {
        BbFixture f = new BbFixture(16).texture(16, 16, 16);
        String c = f.cube(new double[]{0, 0, 0}, new double[]{2, 2, 2}, 0, "");
        JsonObject root = f.json();
        root.add("groups", JsonParser.parseString("[{\"uuid\":\"g1\",\"name\":\"detail\",\"origin\":[1,2,3],\"rotation\":[0,0,0],\"children\":[]}]"));
        f.group("{\"uuid\":\"g1\",\"isOpen\":true,\"children\":[\"" + c + "\"]}");
        JsonObject b = bone(file(convert(f), ".geo.json"), "detail");
        assertEquals("[-1.0,2.0,3.0]", b.getAsJsonArray("pivot").toString());
        assertEquals(1, b.getAsJsonArray("cubes").size());
    }

    @Test
    void duplicateAndOddBoneNamesBecomeUniqueBedrockNames() {
        BbFixture f = new BbFixture(16).texture(16, 16, 16);
        String a = f.cube(new double[]{0, 0, 0}, new double[]{1, 1, 1}, 0, "");
        String b = f.cube(new double[]{2, 0, 0}, new double[]{3, 1, 1}, 0, "");
        f.group(BbFixture.group("g1", "Arm!", new double[]{0, 0, 0}, BbFixture.quoted(a)));
        f.group(BbFixture.group("g2", "arm?", new double[]{0, 0, 0}, BbFixture.quoted(b)));
        JsonObject geometry = file(convert(f), ".geo.json");
        bone(geometry, "arm_");
        bone(geometry, "arm__2");
    }

    @Test
    void bonesWithBehavioursThatNeedTheDisplayBridgeForceFallback() {
        for (String[] c : new String[][]{{"ir_hand", "bone-item"}, {"prarm_head", "bone-player-limb"}, {"tl_ghost", "bone-ik-segment"},
                {"b_hit", "bone-subhitbox"}, {"ob_hit", "bone-subhitbox"}, {"ik[x]_leg", "bone-ik-segment"}, {"seg_tail", "bone-ik-segment"}}) {
            BbFixture f = new BbFixture(16).texture(16, 16, 16);
            String cube = f.cube(new double[]{0, 0, 0}, new double[]{2, 2, 2}, 0, "");
            f.group(BbFixture.group("g", c[0], new double[]{0, 0, 0}, BbFixture.quoted(cube)));
            EntityModelConverter.Result r = convert(f);
            assertFalse(r.entity(), c[0]);
            assertEquals(c[1], r.reason());
            assertEquals("display", r.manifest().get("mode").getAsString());
            assertTrue(r.files().isEmpty());
        }
    }

    @Test
    void hitboxShadowMountAndNametagBonesAreKeptAsMetadataAndNotDrawn() {
        BbFixture f = new BbFixture(16).texture(16, 16, 16);
        String body = f.cube(new double[]{0, 0, 0}, new double[]{2, 2, 2}, 0, "");
        String box = f.cube(new double[]{-4, 0, -4}, new double[]{4, 16, 4}, 0, "");
        f.group(BbFixture.group("g1", "body", new double[]{0, 0, 0}, BbFixture.quoted(body)
                + "," + BbFixture.group("g2", "hitbox", new double[]{0, 0, 0}, BbFixture.quoted(box))
                + "," + BbFixture.group("g3", "shadow", new double[]{0, 0, 0}, "")
                + "," + BbFixture.group("g4", "mount", new double[]{0, 9, 0}, "")
                + "," + BbFixture.group("g5", "tag_name", new double[]{0, 20, 0}, "")));
        EntityModelConverter.Result r = convert(f);
        assertTrue(r.entity(), r.reason());
        JsonObject geometry = file(r, ".geo.json");
        assertFalse(bone(geometry, "hitbox").has("cubes"));
        bone(geometry, "shadow");
        JsonArray bones = r.manifest().getAsJsonArray("bones");
        JsonObject hitbox = null;
        for (var b : bones) if (b.getAsJsonObject().get("kind").getAsString().equals("hitbox")) hitbox = b.getAsJsonObject();
        assertNotNull(hitbox);
        assertEquals("[8.0,16.0,8.0]", hitbox.getAsJsonArray("size").toString());
        assertEquals(-1, hitbox.get("bit").getAsInt());
        assertTrue(r.notices().stream().anyMatch(n -> n.contains("hitbox bone")));
    }

    @Test
    void headBonesFollowTheLookDirection() {
        BbFixture f = new BbFixture(16).texture(16, 16, 16);
        String c = f.cube(new double[]{0, 0, 0}, new double[]{2, 2, 2}, 0, "");
        f.group(BbFixture.group("g", "h_head", new double[]{0, 0, 0}, BbFixture.quoted(c)));
        EntityModelConverter.Result r = convert(f);
        JsonObject animations = file(r, ".animation.json").getAsJsonObject("animations");
        String head = animations.keySet().stream().filter(k -> k.endsWith(".head")).findFirst().orElseThrow();
        assertEquals("q.property('twilight:hx')", animations.getAsJsonObject(head).getAsJsonObject("bones").getAsJsonObject("h_head")
                .getAsJsonArray("rotation").get(0).getAsString());
        JsonObject entity = file(r, ".entity.json").getAsJsonObject("minecraft:client_entity").getAsJsonObject("description");
        assertTrue(entity.getAsJsonObject("animations").has("head"));
    }

    @Test
    void unsupportedContentFallsBackWithOneReason() {
        BbFixture rotated = new BbFixture(16).texture(16, 16, 16);
        String c = rotated.cube(new double[]{0, 0, 0}, new double[]{2, 2, 2}, 0, "");
        rotated.json().getAsJsonArray("elements").get(0).getAsJsonObject().getAsJsonObject("faces").getAsJsonObject("north").addProperty("rotation", 45);
        rotated.group(BbFixture.group("g", "b", new double[]{0, 0, 0}, BbFixture.quoted(c)));
        assertEquals("face-rotation", convert(rotated).reason());

        BbFixture mesh = simple();
        mesh.json().getAsJsonArray("elements").add(JsonParser.parseString("{\"type\":\"mesh\",\"uuid\":\"m\"}"));
        assertEquals("mesh-element", convert(mesh).reason());

        BbFixture noTexture = new BbFixture(16);
        String d = noTexture.cube(new double[]{0, 0, 0}, new double[]{2, 2, 2}, 0, "");
        noTexture.group(BbFixture.group("g", "b", new double[]{0, 0, 0}, BbFixture.quoted(d)));
        assertEquals("texture-missing", convert(noTexture).reason());

        assertEquals("no-geometry", convert(new BbFixture(16).texture(16, 16, 16)).reason());
        assertEquals("parse-error", EntityModelConverter.convert("", "x", "not json".getBytes(StandardCharsets.UTF_8)).reason());
        BbFixture big = new BbFixture(16).texture(64, 3000, 16).texture(64, 3000, 16);
        String e = big.cube(new double[]{0, 0, 0}, new double[]{1, 1, 1}, 0, "");
        String g = big.cube(new double[]{0, 0, 0}, new double[]{1, 1, 1}, 1, "");
        big.group(BbFixture.group("g", "b", new double[]{0, 0, 0}, BbFixture.quoted(e) + "," + BbFixture.quoted(g)));
        assertEquals("texture-too-large", convert(big).reason());
    }

    @Test
    void rejectsReusedOutlinerGroups() {
        BbFixture fixture = simple();
        JsonArray outliner = fixture.json().getAsJsonArray("outliner");
        outliner.add(outliner.get(0).deepCopy());
        assertEquals("reused-outliner-group", convert(fixture).reason());
    }

    @Test
    void invalidUvDimensionsFallBackToDisplayMode() {
        BbFixture fixture = simple();
        fixture.json().getAsJsonArray("textures").get(0).getAsJsonObject().addProperty("uv_width", 0);
        assertEquals("invalid-model-number", convert(fixture).reason());
    }

    @Test
    void rejectsModelsBeforeConvertingMoreBonesThanSupported() {
        BbFixture fixture = simple();
        JsonArray outliner = fixture.json().getAsJsonArray("outliner");
        for (int index = 0; index < EntityModelValidator.MAX_BONES; index++) {
            outliner.add(JsonParser.parseString(BbFixture.group("group-" + index, "bone", new double[3], "")));
        }
        assertEquals("geometry-too-large", convert(fixture).reason());
    }

    @Test
    void notExportedBonesAreSkippedWithTheirSubtree() {
        BbFixture f = new BbFixture(16).texture(16, 16, 16);
        String a = f.cube(new double[]{0, 0, 0}, new double[]{1, 1, 1}, 0, "");
        String b = f.cube(new double[]{2, 0, 0}, new double[]{3, 1, 1}, 0, "");
        f.group(BbFixture.group("g1", "shown", new double[]{0, 0, 0}, BbFixture.quoted(a)));
        f.group(BbFixture.group("g2", "hidden", new double[]{0, 0, 0}, BbFixture.quoted(b)).replace("\"children\"", "\"export\":false,\"children\""));
        EntityModelConverter.Result r = convert(f);
        assertTrue(r.entity());
        assertThrows(AssertionError.class, () -> bone(file(r, ".geo.json"), "hidden"));
    }

    @Test
    void propertyBudgetOverflowFallsBackToDisplay() {
        BbFixture f = new BbFixture(16).texture(16, 16, 16);
        StringBuilder children = new StringBuilder();
        for (int i = 0; i < 400; i++) {
            String c = f.cube(new double[]{i, 0, 0}, new double[]{i + 1, 1, 1}, 0, "");
            if (i > 0) children.append(',');
            children.append(BbFixture.group("g" + i, "part" + i, new double[]{0, 0, 0}, BbFixture.quoted(c)));
        }
        f.group(BbFixture.group("root", "root", new double[]{0, 0, 0}, children.toString()));
        EntityModelConverter.Result r = convert(f);
        assertEquals("property-budget", r.reason());
    }

    @Test
    void rotatedFacesSampleAPreRotatedCopyBelowTheAtlas() throws Exception {
        for (int rotation : new int[]{90, 180, 270}) {
            BbFixture f = new BbFixture(16).texture(16, 16, 16);
            String c = f.cube(new double[]{0, 0, 0}, new double[]{2, 2, 2}, 0, "");
            var north = f.json().getAsJsonArray("elements").get(0).getAsJsonObject().getAsJsonObject("faces").getAsJsonObject("north");
            north.addProperty("rotation", rotation);
            f.group(BbFixture.group("g", "b", new double[]{0, 0, 0}, BbFixture.quoted(c)));
            EntityModelConverter.Result r = convert(f);
            assertTrue(r.entity(), r.reason());
            JsonObject description = file(r, ".geo.json").getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonObject("description");
            assertTrue(description.get("texture_height").getAsInt() > 16, "a strip was added: " + rotation);
            JsonObject uv = bone(file(r, ".geo.json"), "b").getAsJsonArray("cubes").get(0).getAsJsonObject().getAsJsonObject("uv").getAsJsonObject("north");
            assertEquals(16.0, uv.getAsJsonArray("uv").get(1).getAsDouble(), "the copy starts below the 16 px texture");
            // The fixture's north uv is [0,0,2,3]: 2 wide, 3 high; a quarter turn swaps the sides.
            String size = uv.getAsJsonArray("uv_size").toString();
            assertEquals(rotation == 180 ? "[2.0,3.0]" : "[3.0,2.0]", size);
            byte[] png = r.files().entrySet().stream().filter(e -> e.getKey().endsWith(".png")).findFirst().orElseThrow().getValue();
            var atlas = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(png));
            var source = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(BbFixture.png(16, 16)));
            assertEquals(source.getRGB(0, 0), switch (rotation) {
                case 90 -> atlas.getRGB(2, 16);      // top-left goes to the top-right of the copy
                case 180 -> atlas.getRGB(1, 18);     // and to the bottom-right
                default -> atlas.getRGB(0, 17);      // quarter turn the other way: bottom-left
            }, "rotation " + rotation);
        }
    }

    @Test
    void conversionIsDeterministicAndIdsAreNamespaced() {
        EntityModelConverter.Result a = convert(simple()), b = convert(simple());
        assertEquals(a.id(), b.id());
        assertEquals(a.files().keySet(), b.files().keySet());
        for (var e : a.files().entrySet()) assertArrayEquals(e.getValue(), b.files().get(e.getKey()), e.getKey());
        EntityModelConverter.Result other = EntityModelConverter.convert("backend-b", "modelengine/test.bbmodel", simple().bytes());
        assertNotEquals(a.id(), other.id());
        assertNotEquals(a.id(), EntityModelConverter.convert("", "bettermodel/test.bbmodel", simple().bytes()).id());
    }

    @Test
    void batchBuildCountsModelsAndWritesTheManifest() {
        BbFixture bad = new BbFixture(16).texture(16, 16, 16);
        String c = bad.cube(new double[]{0, 0, 0}, new double[]{2, 2, 2}, 0, "");
        bad.group(BbFixture.group("g", "ir_item", new double[]{0, 0, 0}, BbFixture.quoted(c)));
        EntityModels.Output out = EntityModels.build("", Map.of("modelengine/a.bbmodel", simple().bytes(), "bettermodel/b.bbmodel", bad.bytes(),
                "bettermodel/c.bbmodel", "{".getBytes(StandardCharsets.UTF_8)));
        assertEquals(3, out.summary().models());
        assertEquals(1, out.summary().entity());
        assertEquals(2, out.summary().display());
        assertEquals(Map.of("bone-item", 1, "parse-error", 1), out.summary().reasons());
        assertTrue(out.files().containsKey(EntityModels.MANIFEST));
        JsonObject manifest = JsonParser.parseString(new String(out.files().get(EntityModels.MANIFEST), StandardCharsets.UTF_8)).getAsJsonObject();
        assertEquals(3, manifest.getAsJsonArray("models").size());
        assertEquals("bettermodel/b.bbmodel", manifest.getAsJsonArray("models").get(0).getAsJsonObject().get("source").getAsString());
        assertTrue(out.summary().line().contains("1 as entity models"));
    }

    @Test
    void packBuildAddsEntityResourcesOnlyWhenAsked(@org.junit.jupiter.api.io.TempDir java.nio.file.Path root) throws Exception {
        java.nio.file.Path models = root.resolve("blueprints");
        java.nio.file.Files.createDirectories(models);
        java.nio.file.Files.write(models.resolve("pet.bbmodel"), simple().bytes());
        var sources = java.util.List.of(new com.siberanka.twilight.source.ContentSource("modelengine",
                com.siberanka.twilight.source.ContentSource.Kind.MODEL_SOURCE, models, 1));
        var base = new com.siberanka.twilight.config.TwilightConfig(false, true, false, true, 40, 100, 10_000_000, 10_000,
                true, true, java.util.List.of(), "auto", false, false, 3);
        for (String mode : new String[]{"display", "entity"}) {
            var result = new com.siberanka.twilight.compiler.BedrockPackCompiler(root.resolve("data-" + mode), base.withModelsRender(mode))
                    .build(sources, java.util.List.of());
            assertTrue(result.problems().isEmpty(), result.problems().toString());
            try (var zip = new java.util.zip.ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
                boolean has = zip.stream().anyMatch(e -> e.getName().startsWith("entity/tw_m_"));
                assertEquals(mode.equals("entity"), has, mode);
                assertEquals(mode.equals("entity"), zip.getEntry(EntityModels.MANIFEST) != null, mode);
            }
            var report = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(
                    result.outputDirectory().resolve("build-report.json"))).getAsJsonObject();
            assertEquals(mode, report.get("models_render").getAsString());
            assertEquals(mode.equals("entity"), report.has("entity_models"));
            if (mode.equals("entity")) assertEquals(1, report.getAsJsonObject("entity_models").get("entity").getAsInt());
        }
    }
}
