/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.conflicts;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import static org.junit.jupiter.api.Assertions.*;

final class CraftEngineExtensionTest {
    private static final String EMPTY_SHA = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";
    // SHA-256 of exactly 17 MiB of zero bytes.
    private static final String LARGE_SHA = "22427fd5e24f1989afefbda75c8daf74aa02a1d4b2ba47dae755b275d35da5cf";
    private static final String ITEMS = "{\"kind\":\"craftengine:item_registration_plan\",\"format_version\":1,\"unknown\":7,"
            + "\"entries\":[{\"item_type\":\"minecraft:paper\",\"model\":\"example:one\",\"variants\":[{\"resources\":{\"generated\":true}},"
            + "{\"resources\":{\"generated\":true,\"unsupported_reason\":\"unsupported\"}}]},"
            + "{\"item_type\":\"minecraft:stick\",\"model\":\"example:two\",\"variants\":[{\"resources\":{\"generated\":false}}]}]}";
    private static final String BLOCKS = "{\"kind\":\"craftengine:block_registration_plan\",\"format_version\":1,"
            + "\"entries\":[{\"java_state\":\"minecraft:note_block[powered=false,note=0,instrument=harp]\"}],"
            + "\"vanilla_overrides\":[{\"java_state\":\"minecraft:stone[west=true,east=false]\"}],\"extra\":true}";
    @TempDir Path folder;

    @Test
    void worldStateMappingsAndLegacyStatesAreNormalized() throws Exception {
        matchingExtension();
        String blocks = "{\"kind\":\"craftengine:block_registration_plan\",\"format_version\":1,"
                + "\"entries\":[{\"java_state\":\"minecraft:stone[west=true,east=false]\"}],"
                + "\"world_state_mappings\":{\"minecraft:note_block[powered=false,note=0,instrument=harp]\":[1]}}";
        data("craftengine.cedata", true, ITEMS, blocks, EMPTY_SHA, 0, false);
        assertEquals(Set.of("minecraft:stone[east=false,west=true]",
                "minecraft:note_block[instrument=harp,note=0,powered=false]"), probe().blockStates());
    }

    @Test
    void worldStateMappingsRespectKeyCap() throws Exception {
        matchingExtension();
        StringBuilder blocks = new StringBuilder("{\"kind\":\"craftengine:block_registration_plan\",\"format_version\":1,\"world_state_mappings\":{");
        for (int i = 0; i <= 200_000; i++) {
            if (i > 0) blocks.append(',');
            blocks.append("\"minecraft:stone[n=").append(i).append("]\":[]");
        }
        blocks.append("}}");
        data("craftengine.cedata", true, ITEMS, blocks.toString(), EMPTY_SHA, 0, false);
        assertEquals(CraftEngineExtension.Presence.BROKEN, probe().presence());
    }

    @Test
    void absentAndIdle() throws Exception {
        assertEquals(CraftEngineExtension.Presence.ABSENT, probe().presence());
        extension("example.Other");
        assertEquals(CraftEngineExtension.Presence.ABSENT, probe().presence());
        extension("net.momirealms.craftengine.bedrock.geyser.CraftEngineGeyserExtension");
        assertEquals(CraftEngineExtension.Presence.IDLE, probe().presence());
    }

    @Test
    void activeLargePackHasExactKeysAndStableFingerprint() throws Exception {
        matchingExtension();
        data("craftengine.cedata", true, ITEMS, BLOCKS, LARGE_SHA, 17 * 1024 * 1024, false);
        var first = probe();
        assertEquals(CraftEngineExtension.Presence.ACTIVE, first.presence(), first.problem());
        assertEquals(Set.of("minecraft:paper|example:one"), first.itemKeys());
        assertEquals(Set.of("minecraft:note_block[instrument=harp,note=0,powered=false]",
                "minecraft:stone[east=false,west=true]"), first.blockStates());
        assertEquals(Set.of("example:display"), first.displayKeys());
        assertEquals(first.dataSha256(), probe().dataSha256());
        assertEquals(CraftEngineExtension.Presence.BROKEN, CraftEngineExtension.probe(folder, false).presence());
    }

    @Test
    void rejectsMissingFontsInvalidPlansOversizedJsonAndChecksum() throws Exception {
        matchingExtension();
        data("craftengine.cedata", false, ITEMS, BLOCKS, EMPTY_SHA, 0, false);
        assertEquals(CraftEngineExtension.Presence.BROKEN, probe().presence());
        data("craftengine.cedata", true, ITEMS.replace("craftengine:item_registration_plan", "wrong"), BLOCKS, EMPTY_SHA, 0, false);
        assertEquals(CraftEngineExtension.Presence.BROKEN, probe().presence());
        data("craftengine.cedata", true, ITEMS, BLOCKS.replace("\"format_version\":1", "\"format_version\":2"), EMPTY_SHA, 0, false);
        assertEquals(CraftEngineExtension.Presence.BROKEN, probe().presence());
        data("craftengine.cedata", true, ITEMS, BLOCKS, EMPTY_SHA, 0, true);
        assertEquals(CraftEngineExtension.Presence.BROKEN, probe().presence());
        data("craftengine.cedata", true, ITEMS, BLOCKS, "0".repeat(64), 0, false);
        assertEquals(CraftEngineExtension.Presence.BROKEN, probe().presence());
    }

    @Test
    void validatesConfiguredDataFile() throws Exception {
        matchingExtension();
        Path config = folder.resolve("extensions/craftengine/config.yml");
        Files.createDirectories(config.getParent());
        for (String value : new String[]{"../x.cedata", "x.zip", "a/b.cedata"}) {
            Files.writeString(config, "data-file: '" + value + "'\n");
            assertEquals(CraftEngineExtension.Presence.BROKEN, probe().presence(), value);
        }
        Files.writeString(config, "data-file: 'custom.cedata'\n");
        data("custom.cedata", true, ITEMS, BLOCKS, EMPTY_SHA, 0, false);
        assertEquals(CraftEngineExtension.Presence.ACTIVE, probe().presence());
        assertEquals("custom.cedata", probe().dataFileName());
    }

    private CraftEngineExtension.State probe() {
        return CraftEngineExtension.probe(folder, null);
    }

    private void matchingExtension() throws Exception {
        extension("net.momirealms.craftengine.bedrock.geyser.CraftEngineGeyserExtension");
    }

    private void extension(String main) throws Exception {
        Path extensions = Files.createDirectories(folder.resolve("extensions"));
        try (var zip = new ZipOutputStream(Files.newOutputStream(extensions.resolve("craftengine.jar")))) {
            entry(zip, "extension.yml", "id: craftengine\nname: CraftEngine\nmain: " + main + "\nversion: 26.11\n");
        }
    }

    private void data(String name, boolean fonts, String items, String blocks, String sha, int packSize, boolean largeJson) throws Exception {
        Path directory = Files.createDirectories(folder.resolve("extensions/craftengine/data"));
        try (var zip = new ZipOutputStream(Files.newOutputStream(directory.resolve(name)))) {
            if (fonts) {
                if (largeJson) {
                    zip.putNextEntry(new ZipEntry("craftengine/fonts.json"));
                    zeros(zip, 16 * 1024 * 1024 + 1);
                    zip.closeEntry();
                } else entry(zip, "craftengine/fonts.json", "{}");
            }
            entry(zip, "craftengine/items.json", items);
            entry(zip, "craftengine/blocks.json", blocks);
            entry(zip, "craftengine/model_displays.json", "{\"items\":{\"example:display\":{}},\"unknown\":{}}");
            zip.putNextEntry(new ZipEntry("client.mcpack"));
            zeros(zip, packSize);
            zip.closeEntry();
            entry(zip, "craftengine/client.sha256", sha);
        }
    }

    private static void zeros(ZipOutputStream zip, int count) throws Exception {
        byte[] buffer = new byte[8192];
        while (count > 0) {
            int size = Math.min(count, buffer.length);
            zip.write(buffer, 0, size);
            count -= size;
        }
    }

    private static void entry(ZipOutputStream zip, String name, String value) throws Exception {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(value.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    @Test
    void namesFromFilesAreMadePrintableForLogs() {
        assertEquals("a[2Jbc.cedata", CraftEngineExtension.printable("a\u001b[2Jb\nc.cedata"));
        String longName = "x".repeat(500);
        assertEquals("x".repeat(120) + "...", CraftEngineExtension.printable(longName));
        assertEquals("", CraftEngineExtension.printable(null));
    }
}
