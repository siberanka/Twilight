package com.siberanka.twilight.compiler;
import com.google.gson.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class BiomeAmbienceTest {
    @Test void convertsModernAmbientAttributes() {
        JsonObject definitions = new JsonObject(), events = new JsonObject();
        definitions.add("demo:ambient.loop", new JsonObject());
        Map<String, ?> biome = Map.of("attributes", Map.of("audio/ambient_sounds", Map.of(
            "loop", Map.of("sound_id", "demo:ambient.loop"),
            "mood", Map.of("sound", "ambient.soul_sand_valley.mood"),
            "additions", Map.of("sound", "ambient.underwater.loop.additions.rare", "tick_chance", 0.00055))));
        JsonObject result = BiomeAmbience.convert(biome, definitions, events);
        String alias = result.get("loop").getAsString();
        assertEquals("twilight.ambient.64656d6f3a616d6269656e742e6c6f6f70", alias);
        assertEquals("demo:ambient.loop", events.getAsJsonObject(alias).get("sound").getAsString());
        assertEquals("ambient.soulsand_valley.mood", result.get("mood").getAsString());
        assertEquals(0.00055, result.getAsJsonObject("addition").get("chance").getAsDouble());
    }

    @Test void sharedSlotsKeepTheirVanillaAmbienceWhenOnlyOneBiomeDeclaresASound() {
        var slot = new com.siberanka.twilight.world.BiomeSlots.Slot(1, "example", null,
                List.of("demo:loud", "demo:quiet"));
        var slots = new com.siberanka.twilight.world.BiomeSlots(List.of(slot));
        Map<String, byte[]> files = new LinkedHashMap<>();
        var notices = new ArrayList<String>();
        BiomeAmbience.compile(Map.of("demo:loud", Map.of("effects", Map.of("ambient_sound", "ambient.cave"))),
                slots, files, notices);
        assertTrue(files.isEmpty());
        assertEquals(1, notices.size());
    }
}
