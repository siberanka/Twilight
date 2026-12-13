package com.siberanka.twilight.source;

import com.siberanka.twilight.config.TwilightConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class SourceFingerprintTest {
    @TempDir Path root;

    enum Animation { TOOT_HORN }

    public static class Consumable {
        public double consumeSeconds() { return 1000000; }
        public Animation animation() { return Animation.TOOT_HORN; }
    }

    public static class Food {
        public int getNutrition() { return 4; }
        public double getSaturation() { return 2.4; }
        public boolean canAlwaysEat() { return true; }
    }

    @Test void validatesUseFields() {
        var good = new CustomItemDescriptor.Use(OptionalDouble.of(1000000), Optional.of("none"), OptionalInt.of(4),
                OptionalDouble.of(2.4), true, true, true);
        assertEquals(1000000, good.consumeSeconds().orElseThrow());
        assertEquals("none", good.animation().orElseThrow());
        assertEquals(4, good.nutrition().orElseThrow());
        assertEquals(2.4, good.saturation().orElseThrow());
        var bad = new CustomItemDescriptor.Use(OptionalDouble.of(Double.NaN), Optional.of("EAT"), OptionalInt.of(10001),
                OptionalDouble.of(-1), false, true, true);
        assertEquals(OptionalDouble.empty(), bad.consumeSeconds());
        assertEquals(Optional.empty(), bad.animation());
        assertEquals(OptionalInt.empty(), bad.nutrition());
        assertEquals(OptionalDouble.empty(), bad.saturation());
        assertEquals(OptionalDouble.empty(), new CustomItemDescriptor.Use(OptionalDouble.of(10000001), Optional.empty(),
                OptionalInt.empty(), OptionalDouble.empty(), false, true, false).consumeSeconds());
    }

    @Test void convertsReflectedUseValues() throws Exception {
        var use = BukkitItemCollector.convertUse(new Consumable(), new Food());
        // Geyser's mappings do not accept the horn animation, so it is left to Geyser's default.
        assertEquals(Optional.empty(), use.animation());
        assertEquals(1000000, use.consumeSeconds().orElseThrow());
        assertEquals(4, use.nutrition().orElseThrow());
        assertEquals(2.4, use.saturation().orElseThrow());
        assertEquals(true, use.canAlwaysEat());
    }

    @Test void liveUseChangesFingerprint() throws Exception {
        var plain = new CustomItemDescriptor("test", "minecraft:cookie", Optional.of("demo:food"), OptionalInt.empty(), "Food");
        var use = new CustomItemDescriptor.Use(OptionalDouble.of(2), Optional.of("eat"), OptionalInt.of(4),
                OptionalDouble.of(2.4), true, true, true);
        var usable = new CustomItemDescriptor("test", "minecraft:cookie", Optional.of("demo:food"), OptionalInt.empty(),
                "Food", Optional.empty(), Optional.of(use));
        assertNotEquals(SourceFingerprint.compute(List.of(), List.of(plain), config()),
                SourceFingerprint.compute(List.of(), List.of(usable), config()));
    }

    @Test
    void isDeterministicAndChangesWithBytesRatherThanOnlyMetadata() throws Exception {
        Path pack = Files.createDirectories(root.resolve("pack/assets/example/models/item"));
        Path model = pack.resolve("tool.json");
        Files.writeString(model, "alpha");
        ContentSource source = new ContentSource("test", ContentSource.Kind.RESOURCE_PACK,
                root.resolve("pack"), 600);

        String first = SourceFingerprint.compute(List.of(source), List.of(), config());
        String repeated = SourceFingerprint.compute(List.of(source), List.of(), config());
        Files.writeString(model, "bravo"); // Same byte length; content hash must still change.
        String changed = SourceFingerprint.compute(List.of(source), List.of(), config());

        assertEquals(first, repeated);
        assertNotEquals(first, changed);
    }

    @Test
    void everySettingChangesTheFingerprint() throws Exception {
        Path pack = Files.createDirectories(root.resolve("pack/assets/example/models/item"));
        Files.writeString(pack.resolve("tool.json"), "alpha");
        ContentSource source = new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, root.resolve("pack"), 600);
        TwilightConfig base = config();
        String first = SourceFingerprint.compute(List.of(source), List.of(), base);
        assertEquals(first, SourceFingerprint.compute(List.of(source), List.of(), base));
        String vanilla = SourceFingerprint.compute(List.of(source), List.of(), copy(base, true, true, "auto", Map.of()));
        String layout = SourceFingerprint.compute(List.of(source), List.of(), copy(base, false, false, "auto", Map.of()));
        String background = SourceFingerprint.compute(List.of(source), List.of(), copy(base, false, true, "hidden", Map.of()));
        assertNotEquals(first, vanilla);
        assertNotEquals(first, layout);
        assertNotEquals(first, background);
        assertNotEquals(vanilla, layout);
        assertNotEquals(vanilla, background);
        assertNotEquals(layout, background);
    }

    @Test
    void providerSourceOrderDoesNotMatter() throws Exception {
        Path pack = Files.createDirectories(root.resolve("pack/assets/example/models/item"));
        Files.writeString(pack.resolve("tool.json"), "alpha");
        ContentSource source = new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, root.resolve("pack"), 600);
        Map<String, String> first = new LinkedHashMap<>();
        first.put("nexo", "auto");
        first.put("oraxen", "off");
        Map<String, String> second = new LinkedHashMap<>();
        second.put("oraxen", "off");
        second.put("nexo", "auto");
        TwilightConfig base = config();
        assertEquals(SourceFingerprint.compute(List.of(source), List.of(), copy(base, false, true, "auto", first)),
                SourceFingerprint.compute(List.of(source), List.of(), copy(base, false, true, "auto", second)));
    }

    private TwilightConfig copy(TwilightConfig c, boolean vanilla, boolean layout, String background,
                                Map<String, String> providers) {
        return new TwilightConfig(vanilla, c.strict(), c.autoBuildOnStartup(), c.syncProviderChanges(),
                c.startupDelayTicks(), c.providerCommandDelayTicks(), c.maximumSourceBytes(), c.maximumArchiveEntries(),
                c.downloadVanillaAssets(), c.autoDiscoverSources(), c.additionalSources(), c.geyserDirectory(),
                c.deployAfterBuild(), c.reloadAfterDeploy(), c.backupsToKeep(), c.javaContainerLayout(), layout,
                c.javaTextSurfaces(), c.bedrockBiomeMatching(), c.javaGlyphTint(), c.javaTranslations(),
                c.javaTextLayers(), background, providers, c.datapackSources(), c.sendPackToBedrock(),
                c.animatedTextures(), c.modelsRender());
    }

    private TwilightConfig config() {
        return new TwilightConfig(false, true, false, true, 40, 100, 10_000_000, 1000,
                true, true, List.of(), "auto", false, false, 3);
    }
}
