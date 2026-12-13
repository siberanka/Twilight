package com.siberanka.twilight.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TwilightConfigTest {
    private static TwilightConfig config(String nametagBackground) {
        return new TwilightConfig(false, true, true, true, 40, 100, 1_073_741_824L, 100_000, true, true, List.of(),
                "auto", true, true, 3, true, true, true, true, true, true, true, nametagBackground,
                java.util.Map.of("itemsadder", "generated", "oraxen", "off"), true, false);
    }

    @Test
    void yieldedSurfacesPreserveOtherSettings() {
        TwilightConfig original = config("hidden");
        TwilightConfig yielded = original.withYieldedSurfaces();
        assertFalse(yielded.javaContainerLayout());
        assertFalse(yielded.javaTextLayout());
        assertFalse(yielded.javaTextSurfaces());
        assertFalse(yielded.javaGlyphTint());
        assertFalse(yielded.javaTextLayers());
        assertEquals(original.strict(), yielded.strict());
        assertEquals(original.bedrockBiomeMatching(), yielded.bedrockBiomeMatching());
        assertEquals(original.javaTranslations(), yielded.javaTranslations());
        assertEquals(original.providerSources(), yielded.providerSources());
        assertEquals(original.nametagBackground(), yielded.nametagBackground());
    }

    @Test
    void defaultsNeedNoSetup() {
        TwilightConfig shortForm = new TwilightConfig(false, true, true, true, 40, 100, 1_073_741_824L, 100_000, true,
                true, List.of(), "auto", true, true, 3);
        assertEquals("auto", shortForm.nametagBackground());
        assertTrue(shortForm.bedrockBiomeMatching());
        assertTrue(shortForm.javaTextLayers());
    }

    @Test
    void rejectsUnknownNametagBackgrounds() {
        for (String value : TwilightConfig.NAMETAG_BACKGROUNDS) assertEquals(value, config(value).nametagBackground());
        assertThrows(IllegalArgumentException.class, () -> config("sometimes"));
    }

    @Test
    void providerSourcesDefaultToAutomatic() {
        TwilightConfig config = config("auto");
        assertEquals("generated", config.sourceMode("itemsadder"));
        assertEquals("off", config.sourceMode("oraxen"));
        assertEquals("auto", config.sourceMode("nexo"));
        assertFalse(config.sendPackToBedrock());
        assertThrows(IllegalArgumentException.class, () -> new TwilightConfig(false, true, true, true, 40, 100,
                1_073_741_824L, 100_000, true, true, java.util.List.of(), "auto", true, true, 3, true, true, true, true,
                true, true, true, "auto", java.util.Map.of("nexo", "sometimes"), true, true));
    }

    @Test
    void withStrictChangesOnlyStrictness() {
        TwilightConfig strict = config("hidden");
        TwilightConfig relaxed = strict.withStrict(false);
        assertFalse(relaxed.strict());
        assertEquals(strict, relaxed.withStrict(true));
    }

    @Test
    void modelsRenderDefaultsToAutoAndRejectsUnknownModes() {
        TwilightConfig shortForm = new TwilightConfig(false, true, true, true, 40, 100, 1_073_741_824L, 100_000, true,
                true, List.of(), "auto", true, true, 3);
        assertEquals("display", shortForm.modelsRender());
        for (String mode : TwilightConfig.MODELS_RENDER) assertEquals(mode, shortForm.withModelsRender(mode).modelsRender());
        assertThrows(IllegalArgumentException.class, () -> shortForm.withModelsRender("sometimes"));
        org.bukkit.configuration.file.YamlConfiguration yaml = new org.bukkit.configuration.file.YamlConfiguration();
        assertEquals("auto", TwilightConfig.read(yaml, java.nio.file.Path.of(".")).modelsRender(), "config.yml default");
        yaml.set("models.render", " Entity ");
        assertEquals("entity", TwilightConfig.read(yaml, java.nio.file.Path.of(".")).modelsRender());
        assertEquals("entity", shortForm.withModelsRender("entity").withStrict(false).modelsRender(), "other copies keep it");
        assertEquals("entity", shortForm.withModelsRender("entity").withAnimatedTextures("off").modelsRender());
    }

    @Test
    void newConfigUsesAutoAndUpgradesKeepTheExistingEffectiveMode(@TempDir Path dir) throws Exception {
        String bundled;
        try (var resource = getClass().getResourceAsStream("/config.yml")) {
            bundled = new String(java.util.Objects.requireNonNull(resource).readAllBytes(), StandardCharsets.UTF_8);
        }
        var fresh = new org.bukkit.configuration.file.YamlConfiguration();
        fresh.loadFromString(bundled);
        assertEquals("auto", TwilightConfig.read(fresh, dir).modelsRender());
        for (String value : List.of("", "display", "entity", "auto")) {
            Path folder = Files.createDirectory(dir.resolve("upgrade-" + value));
            Path file = folder.resolve("config.yml");
            Files.writeString(file, value.isEmpty() ? "generation:\n  animated-textures: off\n" : "models:\n  render: " + value + "\n");
            var result = com.siberanka.twilight.settings.ConfigMaintenance.run(file, BackendConfigCheck.upgradeDefaults(bundled),
                    new BackendConfigCheck(dir), BackendConfigCheck.FREE_FORM, ignored -> {}, ignored -> {}, java.time.LocalDateTime.now());
            assertNull(result.skipped());
            var upgraded = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(file.toFile());
            assertEquals(value.isEmpty() ? "display" : value, upgraded.getString("models.render"));
        }
    }
}
