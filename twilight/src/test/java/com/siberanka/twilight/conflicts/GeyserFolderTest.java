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

final class GeyserFolderTest {
    @TempDir Path folder;

    @Test
    void describesQuotedAndUnquotedDescriptorsAndSkipsBrokenJar() throws Exception {
        Path extensions = Files.createDirectories(folder.resolve("extensions"));
        String main = "net.momirealms.craftengine.bedrock.geyser.CraftEngineGeyserExtension";
        jar(extensions.resolve("one.jar"), "id: craftengine\nname: CraftEngine\nmain: " + main
                + "\napi: 2.12.1\nversion: 26.11\nauthors: [XiaoMoMi]\n");
        jar(extensions.resolve("two.jar"), "id: 'quoted'\nname: \"Quoted Extension\"\nmain: '" + main + "'\nversion: \"26.11\"\n");
        Files.writeString(extensions.resolve("broken.jar"), "broken");
        assertEquals(Set.of("broken", "one", "two", "craftengine", "quoted", "quoted extension"),
                GeyserFolder.extensions(folder));
        assertEquals(java.util.List.of(
                new GeyserFolder.Info("one.jar", "craftengine", "CraftEngine", main, "26.11"),
                new GeyserFolder.Info("two.jar", "quoted", "Quoted Extension", main, "26.11")), GeyserFolder.describe(folder));
    }

    private static void jar(Path path, String descriptor) throws Exception {
        try (var zip = new ZipOutputStream(Files.newOutputStream(path))) {
            zip.putNextEntry(new ZipEntry("extension.yml"));
            zip.write(descriptor.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
    }
}
