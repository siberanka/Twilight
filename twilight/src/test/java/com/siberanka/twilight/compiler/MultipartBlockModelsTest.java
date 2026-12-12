package com.siberanka.twilight.compiler;
import com.google.gson.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MultipartBlockModelsTest {
    @Test void multipartPartLimitAppliesToSelectedParts() throws Exception {
        JsonArray definitions = new JsonArray();
        for (int i = 0; i < 65; i++) {
            definitions.add(JsonParser.parseString("{\"when\":{\"north\":\"true\"},"
                    + "\"apply\":{\"model\":\"demo:block/part\"}}"));
        }
        var parts = MultipartBlockModels.prepare(definitions);
        assertTrue(MultipartBlockModels.matching(parts, "north=false").isEmpty());
        var selected = MultipartBlockModels.matching(parts, "north=true");
        assertThrows(java.io.IOException.class, () -> MultipartBlockModels.resolve(selected, null, new HashMap<>()));
    }
    private static ResolvedJavaModel uvModel(String to, String faceProperties) {
        JsonObject faces = new JsonObject();
        for (String face : List.of("up", "down", "north", "south", "east", "west")) {
            faces.add(face, JsonParser.parseString(faceProperties).getAsJsonObject());
        }
        JsonObject element = new JsonObject();
        element.add("from", JsonParser.parseString("[0,0,0]"));
        element.add("to", JsonParser.parseString(to));
        element.add("faces", faces);
        JsonArray elements = new JsonArray();
        elements.add(element);
        return new ResolvedJavaModel("demo:part", elements, Map.of(), new JsonObject(), false, false);
    }

    private static double[] numbers(JsonArray array) {
        double[] values = new double[array.size()];
        for (int i = 0; i < values.length; i++) {
            values[i] = array.get(i).getAsDouble();
        }
        return values;
    }

    @Test void uvlockMatchesRotatedDefaultBounds() {
        var model = uvModel("[8,4,16]", "{\"texture\":\"#t\"}");
        for (int[] rotation : new int[][]{{0, 90}, {0, 180}, {0, 270}, {90, 0}}) {
            JsonObject element = MultipartBlockModels.rotate(model, rotation[0], rotation[1], true)
                    .elements().get(0).getAsJsonObject();
            double[] from = numbers(element.getAsJsonArray("from"));
            double[] to = numbers(element.getAsJsonArray("to"));
            JsonObject faces = element.getAsJsonObject("faces");
            assertEquals(6, faces.size());
            for (var entry : faces.entrySet()) {
                assertArrayEquals(BedrockPackCompiler.defaultFaceUv(entry.getKey(), from, to),
                        numbers(entry.getValue().getAsJsonObject().getAsJsonArray("uv")), 0.0001,
                        entry.getKey() + " " + Arrays.toString(rotation));
            }
        }
    }

    @Test void uvlockUsesRotatedFaceCoordinates() {
        // A y quarter-turn maps (x,z) to (16-z,x). The resulting bounds are
        // x=0..16, y=0..4, z=0..8: up is (x,z), north is (16-x,16-y).
        JsonObject element = MultipartBlockModels.rotate(uvModel("[8,4,16]", "{}"), 0, 90, true)
                .elements().get(0).getAsJsonObject();
        JsonObject faces = element.getAsJsonObject("faces");
        assertArrayEquals(new double[]{0, 0, 16, 8}, numbers(faces.getAsJsonObject("up").getAsJsonArray("uv")));
        assertArrayEquals(new double[]{0, 12, 16, 16}, numbers(faces.getAsJsonObject("north").getAsJsonArray("uv")));

        // The up-face corners (0,0) and (8,16) become (16,0) and (0,8).
        var explicit = uvModel("[16,16,16]", "{\"uv\":[0,0,8,16],\"rotation\":90}");
        JsonObject up = MultipartBlockModels.rotate(explicit, 0, 90, true).elements().get(0).getAsJsonObject()
                .getAsJsonObject("faces").getAsJsonObject("up");
        assertArrayEquals(new double[]{0, 0, 16, 8}, numbers(up.getAsJsonArray("uv")));
        assertEquals(90, up.get("rotation").getAsInt());
    }

    @Test void unlockedFaceKeepsAuthoredUvAndTurnsRotation() {
        var model = uvModel("[16,16,16]", "{\"uv\":[0,0,8,16],\"rotation\":90}");
        JsonObject up = MultipartBlockModels.rotate(model, 0, 90, false).elements().get(0).getAsJsonObject()
                .getAsJsonObject("faces").getAsJsonObject("up");
        assertArrayEquals(new double[]{0, 0, 8, 16}, numbers(up.getAsJsonArray("uv")));
        assertEquals(180, up.get("rotation").getAsInt());
    }

    @Test void uvlockPreservesMirroredU() {
        var model = uvModel("[16,16,16]", "{\"uv\":[16,0,0,16]}");
        JsonObject south = MultipartBlockModels.rotate(model, 0, 180, true).elements().get(0).getAsJsonObject()
                .getAsJsonObject("faces").getAsJsonObject("south");
        JsonArray uv = south.getAsJsonArray("uv");
        assertTrue(uv.get(0).getAsDouble() > uv.get(2).getAsDouble());
    }

    @Test void weightedChoiceKeepsFirstOnTie() {
        var alternatives = JsonParser.parseString("""
            [{"model":"demo:first","weight":3},{"model":"demo:second","weight":3}]
            """);
        assertEquals("demo:first", MultipartBlockModels.choose(alternatives).get("model").getAsString());
        var defaultWeight = JsonParser.parseString("""
            [{"model":"demo:default"},{"model":"demo:equal","weight":1}]
            """);
        assertEquals("demo:default", MultipartBlockModels.choose(defaultWeight).get("model").getAsString());
    }
    @Test void matchesNestedOrAndAndSelectsHighestWeight() {
        var condition=JsonParser.parseString("""
            {"AND":[{"north":"true"},{"OR":[{"up":"false"},{"down":"true"}]}]}
            """);
        assertTrue(MultipartBlockModels.matches(condition,Map.of("north","true","up","false","down","false"),0));
        assertFalse(MultipartBlockModels.matches(condition,Map.of("north","true","up","true","down","false"),0));
        assertEquals("demo:b",MultipartBlockModels.choose(JsonParser.parseString("""
            [{"model":"demo:a","weight":2},{"model":"demo:b","weight":3}]
            """)).get("model").getAsString());
    }
    @Test void rotatesNorthFaceToEast() {
        JsonArray elements=JsonParser.parseString("""
            [{"from":[2,2,0],"to":[14,14,2],"faces":{"north":{"texture":"#t"}}}]
            """).getAsJsonArray();
        var model=new ResolvedJavaModel("demo:part",elements,Map.of("t","demo:block/part"),new JsonObject(),false,false);
        JsonObject e=MultipartBlockModels.rotate(model,0,90,false).elements().get(0).getAsJsonObject();
        assertTrue(e.getAsJsonObject("faces").has("east"));
        assertEquals(14.0,e.getAsJsonArray("from").get(0).getAsDouble());
        assertEquals(16.0,e.getAsJsonArray("to").get(0).getAsDouble());
    }
    @Test void chorusDomainsAreComplete() {
        assertEquals(64,CustomBlockCompiler.expand(CustomBlockCompiler.BLOCKS.get("chorus_plant"),"").size());
        assertEquals(6,CustomBlockCompiler.expand(CustomBlockCompiler.BLOCKS.get("chorus_flower"),"").size());
    }

    @Test void chorusConditionsSelectEveryConnectionMask() throws Exception {
        String[] directions = {"north", "east", "south", "west", "up", "down"};
        JsonArray definitions = new JsonArray();
        definitions.add(JsonParser.parseString("{\"apply\":{\"model\":\"demo:block/core\"}}"));
        for (String direction : directions) {
            JsonObject condition = new JsonObject();
            condition.addProperty(direction, "true");
            JsonObject apply = new JsonObject();
            apply.addProperty("model", "demo:block/" + direction);
            JsonObject definition = new JsonObject();
            definition.add("when", condition);
            definition.add("apply", apply);
            definitions.add(definition);
        }
        var parts = MultipartBlockModels.prepare(definitions);
        for (int mask = 0; mask < 64; mask++) {
            List<String> properties = new ArrayList<>();
            Set<String> expected = new HashSet<>();
            expected.add("demo:block/core");
            for (int bit = 0; bit < directions.length; bit++) {
                boolean enabled = (mask & (1 << bit)) != 0;
                properties.add(directions[bit] + "=" + enabled);
                if (enabled) expected.add("demo:block/" + directions[bit]);
            }
            Set<String> actual = new HashSet<>();
            for (var part : MultipartBlockModels.matching(parts, String.join(",", properties))) {
                actual.add(part.name());
            }
            assertEquals(expected, actual, "mask " + mask);
        }
    }
}
