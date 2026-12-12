/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.pack;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class LivePacksTest {
    @Test void snapshotRequiresTheActualOfferedFileEvenIfThePackVersionIsIdentical(@TempDir Path dir) throws IOException {
        Path original = dir.resolve("startup.zip");
        Path mirror = dir.resolve("mirror.zip");
        Path foreign = dir.resolve("foreign.zip");
        pack(original, "original");
        Files.copy(original, mirror);
        pack(foreign, "something different");
        var snapshot = LivePacks.read(original, Logger.getAnonymousLogger());

        assertTrue(snapshot.matchesFile(original));
        assertTrue(snapshot.matchesFile(mirror));
        assertFalse(snapshot.matchesFile(foreign));

        pack(original, "replacement with the same manifest version");
        assertFalse(snapshot.matchesFile(original));
        assertFalse(snapshot.matchesFile(mirror));
    }

    @Test void pinsTheStartupOfferWhenTheDeployedFileChangesBeforeRegistration(@TempDir Path dir) throws IOException {
        Path deployed = dir.resolve("twilight.zip");
        Path startupCopy = dir.resolve("snapshot.zip");
        Path foreign = dir.resolve("foreign.zip");
        pack(deployed, "startup catalog");
        Files.copy(deployed, startupCopy);
        var startup = LivePacks.read(startupCopy, Logger.getAnonymousLogger());

        pack(deployed, "catalog requiring restart");
        pack(foreign, "a different pack with the same manifest");

        assertFalse(startup.matchesFile(deployed));
        assertTrue(startup.matchesFile(startupCopy));
        assertTrue(LivePacks.replaceStartupOffer(deployed, deployed, startup, startup));
        assertFalse(LivePacks.replaceStartupOffer(deployed, foreign, startup, startup));
    }

    private static void pack(Path path, String contents) throws IOException {
        try (var zip = new ZipOutputStream(Files.newOutputStream(path))) {
            zip.putNextEntry(new ZipEntry("manifest.json"));
            zip.write("""
                    {"header":{"uuid":"50a3800c-871f-4c97-a893-59558aa6ed27","version":[1,0,1]}}
                    """.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("contents.txt"));
            zip.write(contents.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
    }
}
