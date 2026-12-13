package com.siberanka.twilight.proxy;

import com.siberanka.twilight.conflicts.ConflictSettings;
import com.siberanka.twilight.conflicts.Owner;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ProxyConflictsTest {
    @TempDir Path plugins;

    @Test
    void craftEngineFiltersMappingsAndBlockStates() {
        var yield = new com.siberanka.twilight.conflicts.Conflicts.CraftEngineYield(true, true, true, true, true,
                java.util.Set.of("minecraft:paper|example:item"),
                java.util.Set.of("minecraft:note_block[note=1,powered=false]"), java.util.Set.of(), "hash");
        assertFalse(CraftEngineFilter.keepItem(yield, "minecraft:paper", "example:item"));
        assertTrue(CraftEngineFilter.keepItem(yield, "minecraft:paper", "example:other"));
        assertTrue(CraftEngineFilter.keepItem(yield, "minecraft:paper", null));
        assertFalse(CraftEngineFilter.keepBlock(yield, "minecraft:note_block[powered=false,note=1]"));
        assertTrue(CraftEngineFilter.keepBlock(yield, "minecraft:stone"));
        var none = com.siberanka.twilight.conflicts.Conflicts.CraftEngineYield.NONE;
        assertTrue(CraftEngineFilter.keepItem(none, "minecraft:paper", "example:item"));
        assertTrue(CraftEngineFilter.keepBlock(none, "minecraft:note_block[powered=false,note=1]"));
        var root = com.google.gson.JsonParser.parseString("{\"format_version\":2,\"items\":{\"minecraft:paper\":["
                + "{\"type\":\"definition\",\"model\":\"example:item\",\"bedrock_identifier\":\"twilight:a\"},"
                + "{\"type\":\"legacy\",\"custom_model_data\":1,\"bedrock_identifier\":\"twilight:b\"}]}}").getAsJsonObject();
        var merged = ItemMappings.merge(java.util.Map.of("server", root));
        var filtered = ItemMappings.filter(merged, yield);
        assertEquals(2, merged.count());
        assertEquals(1, filtered.count());
        assertEquals("legacy", filtered.mappings().getAsJsonObject("items").getAsJsonArray("minecraft:paper")
                .get(0).getAsJsonObject().get("type").getAsString());
        assertEquals(2, ItemMappings.filter(merged, none).count());
    }

    @Test
    void craftEngineCapabilityFollowsYield() {
        int base = com.siberanka.twilight.protocol.PackChannel.ITEM_DISPLAYS;
        int flag = com.siberanka.twilight.protocol.PackChannel.CRAFTENGINE_EXTENSION;
        assertEquals(base | flag, ProxyCore.craftEngineCapability(base, true));
        assertEquals(base, ProxyCore.craftEngineCapability(base | flag, false));
    }

    @Test
    void theSectionIsOptionalAndValidated() {
        assertEquals(ConflictSettings.DEFAULTS, ProxyConfig.parse("packs:\n  default: auto\n").conflicts());
        ProxyConfig custom = ProxyConfig.parse("packs:\n  default: auto\nintegrations:\n  conflicts:\n    model-bones: other\n"
                + "    display-entities: twilight\n    foreign-mappings: retire\n    max-notices: 4\n");
        assertEquals(Owner.OTHER, custom.conflicts().modelBones());
        assertEquals(Owner.TWILIGHT, custom.conflicts().displayEntities());
        assertEquals(ConflictSettings.Foreign.RETIRE, custom.conflicts().foreignMappings());
        assertEquals(4, custom.conflicts().maxNotices());
        assertThrows(IllegalArgumentException.class, () -> ProxyConfig.parse("packs:\n  default: auto\nintegrations:\n  conflicts:\n    model-bones: both\n"));
    }

    @Test
    void theShippedDefaultsParseToTheDefaults() throws IOException {
        try (var in = ProxyConfig.class.getResourceAsStream("/proxy-config.yml")) {
            assertEquals(ConflictSettings.DEFAULTS, ProxyConfig.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8)).conflicts());
        }
    }

    @Test
    void detectsGeyserModelEngineInTheProxysGeyserFolder() throws IOException {
        Path own = plugins.resolve("twilight-proxy");
        Files.createDirectories(own);
        Path extensions = plugins.resolve("Geyser-Velocity/extensions");
        Files.createDirectories(extensions);
        Files.createDirectories(plugins.resolve("GeyserUtils"));
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(extensions.resolve("GeyserModelEngineExtension.jar")))) {
            zip.putNextEntry(new ZipEntry("extension.yml"));
            zip.write("name: GeyserModelEngineExtension\nid: geysermodelengineextension\n".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        var assessment = ProxyConflicts.assess(own, null, ConflictSettings.DEFAULTS);
        assertTrue(assessment.showModelBones(), "Twilight keeps drawing by default");
        assertFalse(ProxyConflicts.assess(own, null, new ConflictSettings(true, Owner.OTHER, Owner.AUTO, ConflictSettings.Foreign.REPORT, 10)).showModelBones());
        assertTrue(assessment.registerDisplays());
        assertTrue(ProxyConflicts.environment(own, null, "1.0.2").proxy());
    }

    @Test
    void aProxyWithoutGeyserOrExtensionsChangesNothing() throws IOException {
        Path own = plugins.resolve("twilight-proxy");
        Files.createDirectories(own);
        var assessment = ProxyConflicts.assess(own, null, ConflictSettings.DEFAULTS);
        assertTrue(assessment.showModelBones() && assessment.registerDisplays());
        assertTrue(ProxyConflicts.geyserFolder(own).isEmpty());
    }

    @Test
    void craftEngineExtensionYieldsOnlyWithData() throws IOException {
        Path own = Files.createDirectories(plugins.resolve("twilight-proxy"));
        Path extensions = Files.createDirectories(plugins.resolve("Geyser-Velocity/extensions"));
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(extensions.resolve("craftengine.jar")))) {
            zip.putNextEntry(new ZipEntry("extension.yml"));
            zip.write(("id: craftengine\nname: CraftEngine\n"
                    + "main: net.momirealms.craftengine.bedrock.geyser.CraftEngineGeyserExtension\n"
                    + "api: 2.12.1\nversion: 26.11\nauthors: [XiaoMoMi]\n").getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        var idle = ProxyConflicts.assess(own, null, ConflictSettings.DEFAULTS);
        assertTrue(idle.registerDisplays());
        assertTrue(idle.findings().stream().anyMatch(f -> f.id().equals("craftengine-extension-idle")
                && f.level() == com.siberanka.twilight.conflicts.Conflicts.Level.INFO));
        Path data = Files.createDirectories(extensions.resolve("craftengine/data")).resolve("craftengine.cedata");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(data))) {
            zip.putNextEntry(new ZipEntry("craftengine/fonts.json"));
            zip.write("{}".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("client.mcpack"));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("craftengine/client.sha256"));
            // SHA-256 of an empty client pack.
            zip.write("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        var active = ProxyConflicts.assess(own, null, ConflictSettings.DEFAULTS);
        assertFalse(active.registerDisplays());
        assertTrue(active.findings().stream().anyMatch(f -> f.id().equals("craftengine-extension")
                && f.level() == com.siberanka.twilight.conflicts.Conflicts.Level.INFO
                && f.text().contains("Twilight leaves CraftEngine's items, block states")));
    }

    @Test
    void foreignMappingFilesAreReportedOrRetired() throws IOException {
        Path geyser = plugins.resolve("Geyser-Velocity");
        Files.createDirectories(geyser.resolve("custom_mappings"));
        Files.writeString(geyser.resolve("custom_mappings/twilight-proxy_item_mappings.json"),
                "{\"items\":{\"minecraft:paper\":[{\"custom_model_data\":10000}]}}");
        Files.writeString(geyser.resolve("custom_mappings/j2b.json"), "{\"items\":{\"minecraft:paper\":[{\"custom_model_data\":10000}]}}");
        java.util.List<String> logged = new java.util.ArrayList<>();
        assertEquals(0, ProxyConflicts.foreign(geyser, ConflictSettings.DEFAULTS, plugins.resolve("twilight-proxy/retired"),
                (message, failure) -> logged.add(message)));
        assertEquals(1, logged.size());
        assertTrue(logged.get(0).startsWith("Conflict: "));
        assertTrue(Files.exists(geyser.resolve("custom_mappings/j2b.json")), "report mode changes nothing");
        var retire = new ConflictSettings(true, Owner.AUTO, Owner.AUTO, ConflictSettings.Foreign.RETIRE, 10);
        assertEquals(1, ProxyConflicts.foreign(geyser, retire, plugins.resolve("twilight-proxy/retired"), (message, failure) -> logged.add(message)));
        assertFalse(Files.exists(geyser.resolve("custom_mappings/j2b.json")));
    }
}
