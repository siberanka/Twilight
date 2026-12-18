/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.text;

import com.siberanka.twilight.integration.text.TextDump;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Packet capture output and its opt-in switch. */
class TextDumpTest {
    @TempDir
    Path directory;

    @Test
    void propertyUnsetDisablesDump() {
        String previous = System.getProperty("twilight.textDump");
        try {
            System.clearProperty("twilight.textDump");
            assertNull(TextDump.fromSystemProperty());
        } finally {
            restoreProperty(previous);
        }
    }

    @Test
    void writesPacketComparisons() throws Exception {
        Path file = directory.resolve("packets.txt");
        String previous = System.getProperty("twilight.textDump");
        try {
            System.setProperty("twilight.textDump", file.toString());
            TextDump dump = TextDump.fromSystemProperty();
            assertNotNull(dump);
            String unchanged = "same";
            dump.record("First", "player", "original", "rewritten");
            dump.record("Second", "player", unchanged, unchanged);
            dump.close();
            String output = Files.readString(file, StandardCharsets.UTF_8);
            assertEquals(2, output.lines().filter(line -> line.startsWith("=== ")).count());
            assertTrue(output.contains(" First player=player\nBEFORE: original\nAFTER: rewritten\n"));
            assertTrue(output.contains(" Second player=player\nBEFORE: same\nAFTER: (unchanged)\n"));
            assertEquals(1, output.split("\\(unchanged\\)", -1).length - 1);
        } finally {
            restoreProperty(previous);
        }
    }

    @Test
    void cutsLongPacketText() throws Exception {
        Path file = directory.resolve("long.txt");
        String previous = System.getProperty("twilight.textDump");
        try {
            System.setProperty("twilight.textDump", file.toString());
            TextDump dump = TextDump.fromSystemProperty();
            assertNotNull(dump);
            dump.record("Long", "player", "x".repeat(70000), "after");
            dump.close();
            String output = Files.readString(file, StandardCharsets.UTF_8);
            assertTrue(output.contains("...(cut)"));
            assertTrue(output.lines().allMatch(line -> line.length() <= 65536 + 20));
            assertTrue(output.contains("BEFORE: " + "x".repeat(65536) + "...(cut)\n"));
        } finally {
            restoreProperty(previous);
        }
    }

    private static void restoreProperty(String previous) {
        if (previous == null) {
            System.clearProperty("twilight.textDump");
        } else {
            System.setProperty("twilight.textDump", previous);
        }
    }
}
