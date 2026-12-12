package com.siberanka.twilight.network;
import com.google.gson.JsonParser;
import org.cloudburstmc.nbt.NbtMap;
import org.junit.jupiter.api.Test;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
class FishingRodButtonsTest {
    private static void catalog(java.nio.file.Path path, String json) throws java.io.IOException {
        try (var zip = new java.util.zip.ZipOutputStream(java.nio.file.Files.newOutputStream(path))) {
            zip.putNextEntry(new java.util.zip.ZipEntry("twilight/geyser_item_mappings.json"));
            zip.write(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.closeEntry();
        }
    }

    @Test void rejectsOversizedCatalog(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
        var path = dir.resolve("pack.zip");
        catalog(path, "{\"items\":{\"minecraft:fishing_rod\":[{\"bedrock_identifier\":\"twilight:rod\"}]}}"
                + " ".repeat(8388609));
        assertEquals(Map.of(), FishingRodButtons.read(path, java.util.logging.Logger.getAnonymousLogger()));
    }

    @Test void rejectsCatalogBeyondNestingLimit(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
        var path = dir.resolve("pack.zip");
        catalog(path, "{\"items\":{\"minecraft:fishing_rod\":[{\"bedrock_identifier\":\"twilight:rod\"}]},\"extra\":"
                + "[".repeat(64) + "0" + "]".repeat(64) + "}");
        assertEquals(Map.of(), FishingRodButtons.read(path, java.util.logging.Logger.getAnonymousLogger()));
    }
    @Test void readsIdleAndCastMappingsOnly() {
        var items=JsonParser.parseString("""
            {"minecraft:fishing_rod":[{"bedrock_identifier":"twilight:rod"},{"bedrock_identifier":"twilight:rod_cast","predicate":{"property":"fishing_rod_cast"}}],
            "minecraft:paper":[{"bedrock_identifier":"twilight:wings"}]}
            """).getAsJsonObject();
        assertEquals(Map.of("twilight:rod","Cast","twilight:rod_cast","Reel In"),FishingRodButtons.selectors(items));
    }
    @Test void addsButtonWithoutMutatingOriginalComponents() {
        var input=NbtMap.builder().putCompound("components",NbtMap.builder()
                .putCompound("minecraft:icon",NbtMap.builder().putString("value","rod").build()).build()).build();
        var result=FishingRodButtons.rewrite(input,"Cast");
        assertEquals("Cast",result.getCompound("components").getCompound("minecraft:interact_button").getString("value"));
        assertEquals(input.getCompound("components").getCompound("minecraft:icon"),result.getCompound("components").getCompound("minecraft:icon"));
        assertFalse(input.getCompound("components").containsKey("minecraft:interact_button"));
        assertSame(result,FishingRodButtons.rewrite(result,"Reel In"));
    }

    @Test void readsTheGeneratedExpectedValueAndIgnoresUnrelatedPredicateValues() {
        var items = JsonParser.parseString("""
                {"minecraft:fishing_rod":[
                  {"bedrock_identifier":"twilight:idle","predicate":{"type":"condition","property":"fishing_rod_cast","expected":false}},
                  {"bedrock_identifier":"twilight:cast","predicate":[{"property":"damaged","expected":false},{"property":"fishing_rod_cast","expected":true}]},
                  {"bedrock_identifier":"twilight:other","predicate":{"property":"custom_model_data","value":"fishing_rod_cast"}}
                ]}
                """).getAsJsonObject();
        assertEquals(Map.of("twilight:idle", "Cast", "twilight:cast", "Reel In", "twilight:other", "Cast"),
                FishingRodButtons.selectors(items));
    }
}
