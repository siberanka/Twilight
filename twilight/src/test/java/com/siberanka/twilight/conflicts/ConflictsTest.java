package com.siberanka.twilight.conflicts;

import com.siberanka.twilight.conflicts.Conflicts.Assessment;
import com.siberanka.twilight.conflicts.Conflicts.Finding;
import com.siberanka.twilight.conflicts.Conflicts.Level;
import com.siberanka.twilight.protocol.PackChannel;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ConflictsTest {
    @Test
    void proxyCraftEngineYieldAndLocalPrecedence() {
        var absent = CraftEngineExtension.State.absent();
        var env = new Environment(false, "Paper", Set.of(), Set.of(), false, "", false, 0, false, absent, true);
        var assessment = Conflicts.assess(env, ConflictSettings.DEFAULTS);
        var yield = assessment.craftEngine();
        assertTrue(yield.active());
        assertFalse(yield.items());
        assertFalse(yield.blocks());
        assertTrue(yield.displays());
        assertTrue(yield.surfaces());
        assertEquals("proxy", yield.fingerprint());
        assertEquals(Level.INFO, find(assessment, "craftengine-extension-proxy").level());
        var active = new CraftEngineExtension.State(CraftEngineExtension.Presence.ACTIVE, "", "", "hash", 1, 1,
                true, true, Set.of("minecraft:paper|example:item"), Set.of("minecraft:stone"), Set.of(), "");
        var local = new Environment(false, "Paper", Set.of(), Set.of(), true, "", false, 0, false, active, true);
        var full = Conflicts.assess(local, ConflictSettings.DEFAULTS).craftEngine();
        assertTrue(full.items());
        assertTrue(full.blocks());
        assertTrue(full.displays());
        assertTrue(full.surfaces());
        assertEquals("hash", full.fingerprint());
        var settings = new ConflictSettings(true, Owner.AUTO, Owner.AUTO, ConflictSettings.Foreign.REPORT, 10, Owner.TWILIGHT);
        var forced = Conflicts.assess(env, settings);
        assertFalse(forced.craftEngine().active());
        assertEquals(Level.WARN, find(forced, "craftengine-extension-both").level());
    }
    private static Environment backend(Set<String> plugins, Set<String> extensions) {
        return new Environment(false, "Paper 1.21.4", plugins, extensions, true, "Geyser-Spigot 2.11", false, 0, false);
    }

    private static Finding find(Assessment assessment, String id) {
        return assessment.findings().stream().filter(finding -> finding.id().equals(id)).findFirst().orElse(null);
    }

    @Test
    void nothingInstalledMeansTwilightShowsEverything() {
        Assessment assessment = Conflicts.assess(backend(Set.of("Geyser-Spigot", "floodgate"), Set.of()), ConflictSettings.DEFAULTS);
        assertTrue(assessment.findings().isEmpty());
        assertTrue(assessment.showModelBones());
        assertTrue(assessment.registerDisplays());
    }

    @Test
    void autoKeepsDrawingModelsAndWarnsWithTheFix() {
        Assessment assessment = Conflicts.assess(backend(Set.of("GeyserModelEngine", "GeyserUtils", "ModelEngine"),
                Set.of("GeyserModelEngineExtension", "geysermodelengineextension", "geyserutils")), ConflictSettings.DEFAULTS);
        assertTrue(assessment.showModelBones(), "GeyserModelEngine may draw nothing for a model: Twilight keeps drawing");
        assertTrue(assessment.registerDisplays(), "furniture displays are not affected");
        Finding finding = find(assessment, "model-bones");
        assertNotNull(finding);
        assertEquals(Level.WARN, finding.level());
        assertTrue(finding.summary().contains("GeyserModelEngine is installed: Bedrock players may see models twice"));
        assertTrue(finding.fix().contains("docs/MIGRATION.md") && finding.fix().contains("model-bones: other"), "names the removal and the setting");
    }

    @Test
    void otherLeavesModelBonesToGeyserModelEngine() {
        var settings = new ConflictSettings(true, Owner.OTHER, Owner.AUTO, ConflictSettings.Foreign.REPORT, 10);
        Assessment assessment = Conflicts.assess(backend(Set.of("GeyserModelEngine", "GeyserUtils"),
                Set.of("geysermodelengineextension")), settings);
        assertFalse(assessment.showModelBones(), "one owner per model: GeyserModelEngine");
        Finding finding = find(assessment, "model-bones");
        assertEquals(Level.INFO, finding.level());
        assertTrue(finding.text().contains("model-bones"));
    }

    @Test
    void forcingTwilightWithGeyserModelEngineWarnsAboutDoubleModels() {
        var settings = new ConflictSettings(true, Owner.TWILIGHT, Owner.AUTO, ConflictSettings.Foreign.REPORT, 10);
        Assessment assessment = Conflicts.assess(backend(Set.of("GeyserModelEngine", "GeyserUtils"),
                Set.of("geysermodelengineextension")), settings);
        assertTrue(assessment.showModelBones());
        Finding finding = find(assessment, "model-bones");
        assertEquals(Level.WARN, finding.level());
        assertTrue(finding.summary().contains("twice"));
        assertFalse(finding.text().contains("MIGRATION"), "an explicit choice gets no removal hint");
    }

    @Test
    void otherWithoutAnyRendererWarnsThatModelsAreInvisible() {
        var settings = new ConflictSettings(true, Owner.OTHER, Owner.AUTO, ConflictSettings.Foreign.REPORT, 10);
        Assessment assessment = Conflicts.assess(backend(Set.of(), Set.of()), settings);
        assertFalse(assessment.showModelBones());
        assertEquals(Level.WARN, find(assessment, "model-bones").level());
    }

    @Test
    void pluginWithoutItsGeyserExtensionOrUtilsIsReported() {
        Assessment assessment = Conflicts.assess(backend(Set.of("GeyserModelEngine"), Set.of()), ConflictSettings.DEFAULTS);
        assertTrue(assessment.showModelBones(), "nothing renders the models, so Twilight does");
        assertNotNull(find(assessment, "model-extension-missing"));
        assertNotNull(find(assessment, "geyserutils-missing"));
    }

    @Test
    void anotherDisplayExtensionKeepsTwilightsBridgeOff() {
        for (String extension : new String[]{"geyserdisplayentity", "scaffoldingextension"}) {
            Assessment assessment = Conflicts.assess(backend(Set.of("Nexo"), Set.of(extension)), ConflictSettings.DEFAULTS);
            assertFalse(assessment.registerDisplays(), extension);
            assertEquals(Level.INFO, find(assessment, "display-entities").level());
        }
    }

    @Test
    void aScaffoldingPluginAloneDoesNotSwitchTheBridgeOff() {
        Assessment assessment = Conflicts.assess(backend(Set.of("Nexo", "Scaffolding"), Set.of()), ConflictSettings.DEFAULTS);
        assertTrue(assessment.registerDisplays(), "only a Geyser extension can own the display entities");
    }

    @Test
    void displayEntitiesTwilightWarnsAboutTheRace() {
        var settings = new ConflictSettings(true, Owner.AUTO, Owner.TWILIGHT, ConflictSettings.Foreign.REPORT, 10);
        Assessment assessment = Conflicts.assess(backend(Set.of(), Set.of("geyserdisplayentity")), settings);
        assertTrue(assessment.registerDisplays());
        assertEquals(Level.WARN, find(assessment, "display-entities").level());
    }

    @Test
    void modeOffDetectsNothing() {
        var settings = new ConflictSettings(false, Owner.AUTO, Owner.AUTO, ConflictSettings.Foreign.REPORT, 10);
        Assessment assessment = Conflicts.assess(backend(Set.of("GeyserModelEngine"), Set.of("geysermodelengineextension", "geyserdisplayentity")), settings);
        assertTrue(assessment.findings().isEmpty());
        assertTrue(assessment.showModelBones());
        assertTrue(assessment.registerDisplays());
    }

    @Test
    void otherPackSendersAreNamed() {
        Assessment assessment = Conflicts.assess(backend(Set.of("BedrockBundler"), Set.of()), ConflictSettings.DEFAULTS);
        assertEquals(Level.WARN, find(assessment, "pack-sender-bedrockbundler").level());
    }

    @Test
    void twoGeysersAreAnInformationNotAnError() {
        var env = new Environment(false, "Paper", Set.of(), Set.of(), true, "Geyser", false, 10002, true);
        assertEquals(Level.INFO, find(Conflicts.assess(env, ConflictSettings.DEFAULTS), "two-geysers").level());
    }

    @Test
    void proxyWithTheExtensionKeepsDrawingByDefaultAndYieldsOnOther() {
        var env = new Environment(true, "Velocity", Set.of("geyserutils"), Set.of("geysermodelengineextension"), true, "Geyser", false, 0, false);
        assertTrue(Conflicts.assess(env, ConflictSettings.DEFAULTS).showModelBones());
        var other = new ConflictSettings(true, Owner.OTHER, Owner.AUTO, ConflictSettings.Foreign.REPORT, 10);
        assertFalse(Conflicts.assess(env, other).showModelBones());
    }

    @Test
    void versionsOfTheTwoHalvesAreComparedByMinor() {
        assertNull(Conflicts.versionMismatch(10002, 10005, false), "patch differences are fine");
        assertNull(Conflicts.versionMismatch(10002, 0, false), "an older proxy says nothing");
        Finding finding = Conflicts.versionMismatch(10002, 10100, false);
        assertNotNull(finding);
        assertTrue(finding.text().contains("1.0.2") && finding.text().contains("1.1.0"));
    }

    @Test
    void versionCodesRoundTrip() {
        assertEquals(10002, Environment.versionCode("1.0.2-pre.3"));
        assertEquals(10100, Environment.versionCode("1.1"));
        assertEquals(0, Environment.versionCode("garbage"));
        assertEquals("1.0.2", Environment.describe(10002));
        int flags = PackChannel.withVersion(PackChannel.ITEM_DISPLAYS, 10002);
        assertEquals(10002, PackChannel.versionOf(flags));
        assertTrue(new PackChannel.Capabilities(0, flags).has(PackChannel.ITEM_DISPLAYS), "old readers still see the feature bit");
        assertEquals(0, PackChannel.versionOf(PackChannel.ITEM_DISPLAYS), "a proxy without a version announces 0");
    }

    @Test
    void settingsParseAndRejectInvalidValues() {
        assertEquals(ConflictSettings.DEFAULTS, ConflictSettings.parse(key -> null));
        var parsed = ConflictSettings.parse(Map.<String, Object>of("mode", "off", "model-bones", "OTHER", "foreign-mappings", "retire",
                "max-notices", 3)::get);
        assertFalse(parsed.enabled());
        assertEquals(Owner.OTHER, parsed.modelBones());
        assertEquals(ConflictSettings.Foreign.RETIRE, parsed.foreignMappings());
        assertEquals(3, parsed.maxNotices());
        assertThrows(IllegalArgumentException.class, () -> ConflictSettings.parse(Map.<String, Object>of("model-bones", "both")::get));
        assertThrows(IllegalArgumentException.class, () -> ConflictSettings.parse(Map.<String, Object>of("max-notices", 0)::get));
        assertThrows(IllegalArgumentException.class, () -> ConflictSettings.parse(Map.<String, Object>of("foreign-mappings", "delete")::get));
    }

    @Test
    void craftEngineOwnerMatrixAndIdleFinding() {
        for (CraftEngineExtension.Presence presence : CraftEngineExtension.Presence.values()) {
            var state = new CraftEngineExtension.State(presence, "26.11", "craftengine.cedata", "hash", 1, 1,
                    true, true, Set.of("minecraft:paper|example:item"), Set.of(), Set.of(), "invalid");
            var env = new Environment(false, "Paper", Set.of(), Set.of(), true, "", false, 0, false, state, false);
            for (Owner owner : Owner.values()) {
                var settings = new ConflictSettings(true, Owner.AUTO, Owner.AUTO, ConflictSettings.Foreign.REPORT, 10, owner);
                var assessment = Conflicts.assess(env, settings);
                boolean yields = owner == Owner.OTHER || (owner == Owner.AUTO && presence == CraftEngineExtension.Presence.ACTIVE);
                assertEquals(yields, assessment.craftEngine().active());
                assertEquals(!yields, assessment.registerDisplays());
                assertTrue(assessment.showModelBones());
                if (presence == CraftEngineExtension.Presence.IDLE && owner == Owner.AUTO) {
                    assertEquals(1, assessment.findings().size());
                    assertEquals(Level.INFO, find(assessment, "craftengine-extension-idle").level());
                }
            }
        }
        assertEquals(Owner.AUTO, ConflictSettings.parse(key -> null).craftEngine());
        assertEquals(Owner.OTHER, ConflictSettings.parse(Map.<String, Object>of("craftengine-extension", "OTHER")::get).craftEngine());
        assertEquals("integrations.conflicts.craftengine-extension must be auto, twilight or other",
                assertThrows(IllegalArgumentException.class,
                        () -> ConflictSettings.parse(Map.<String, Object>of("craftengine-extension", "banana")::get)).getMessage());
    }

    @Test
    void craftEngineProbeReportsIdleActiveAndBroken(@org.junit.jupiter.api.io.TempDir java.nio.file.Path folder) throws Exception {
        var extensions = java.nio.file.Files.createDirectories(folder.resolve("extensions"));
        try (var zip = new java.util.zip.ZipOutputStream(java.nio.file.Files.newOutputStream(extensions.resolve("craftengine.jar")))) {
            zip.putNextEntry(new java.util.zip.ZipEntry("extension.yml"));
            zip.write(("id: craftengine\nname: CraftEngine\nmain: example.CraftEngineGeyserExtension\nversion: 26.11\n")
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        assertEquals(CraftEngineExtension.Presence.IDLE, CraftEngineExtension.probe(folder, null).presence());
        var data = java.nio.file.Files.createDirectories(extensions.resolve("craftengine/data")).resolve("craftengine.cedata");
        try (var zip = new java.util.zip.ZipOutputStream(java.nio.file.Files.newOutputStream(data))) {
            zip.putNextEntry(new java.util.zip.ZipEntry("craftengine/fonts.json"));
            zip.write("{}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new java.util.zip.ZipEntry("client.mcpack"));
            zip.closeEntry();
            zip.putNextEntry(new java.util.zip.ZipEntry("craftengine/client.sha256"));
            // SHA-256 of the empty client pack.
            zip.write("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        assertEquals(CraftEngineExtension.Presence.ACTIVE, CraftEngineExtension.probe(folder, null).presence());
        assertEquals(CraftEngineExtension.Presence.BROKEN, CraftEngineExtension.probe(folder, false).presence());
        assertEquals("minecraft:note_block[instrument=harp,note=0,powered=false]",
                CraftEngineExtension.blockKey("minecraft:note_block[powered=false,instrument=harp,note=0]"));
    }
}
