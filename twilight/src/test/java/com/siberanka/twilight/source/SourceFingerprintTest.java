package com.siberanka.twilight.source;

import com.siberanka.twilight.config.TwilightConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class SourceFingerprintTest {
    @TempDir Path root;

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
