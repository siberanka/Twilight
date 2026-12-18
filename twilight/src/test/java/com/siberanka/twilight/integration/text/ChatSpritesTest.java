/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.text;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class ChatSpritesTest {
    private static final String STONE = "minecraft:blocks|minecraft:block/stone";
    @TempDir Path directory;

    @Test void validatesNormalizedKeys() {
        assertTrue(ChatSprites.valid(STONE));
        assertFalse(ChatSprites.valid(null));
        assertFalse(ChatSprites.valid("a|b|c"));
        assertFalse(ChatSprites.valid("x"));
        assertFalse(ChatSprites.valid("minecraft:blocks|../x"));
        assertFalse(ChatSprites.valid("blocks|minecraft:block/stone"));
        assertFalse(ChatSprites.valid("minecraft:blocks|block/stone"));
    }

    @Test void recordsOnceAndRoundTrips() throws Exception {
        Path file = directory.resolve("sprites.txt");
        Logger logger = Logger.getLogger(ChatSpritesTest.class.getName());
        ChatSprites sprites = ChatSprites.start(logger, file);
        List<String> added = new ArrayList<>();
        sprites.onNew(added::add);
        sprites.record(STONE);
        sprites.record(STONE);
        sprites.record("bad");
        assertEquals(List.of(STONE), added);
        assertEquals(Set.of(STONE), sprites.keys());
        long deadline = System.nanoTime() + 10_000_000_000L;
        while ((!Files.isRegularFile(file) || !Files.readAllLines(file).contains(STONE))
                && System.nanoTime() < deadline) Thread.sleep(20);
        assertEquals(List.of(STONE), Files.readAllLines(file, StandardCharsets.UTF_8));
        assertEquals(Set.of(STONE), ChatSprites.start(logger, file).keys());
        sprites.close();
        sprites.record("minecraft:blocks|minecraft:block/dirt");
        assertEquals(List.of(STONE), added);
        while ((!Files.isRegularFile(file) || Files.readAllLines(file).size() != 2)
                && System.nanoTime() < deadline) Thread.sleep(20);
        assertEquals(Set.of(STONE, "minecraft:blocks|minecraft:block/dirt"), Set.copyOf(Files.readAllLines(file)));
    }

    @Test void loadIgnoresInvalidLines() throws Exception {
        Path file = directory.resolve("sprites.txt");
        Files.write(file, List.of(STONE, "a|b|c", "minecraft:blocks|../x", "blocks|block/stone"));
        assertEquals(Set.of(STONE), ChatSprites.start(Logger.getLogger("chat-sprites-load"), file).keys());
    }

    @Test void boundsKeysAndWarnsOnce() throws Exception {
        Logger logger = Logger.getLogger("chat-sprites-bound");
        logger.setUseParentHandlers(false);
        List<String> warnings = new ArrayList<>();
        Handler handler = new Handler() {
            @Override public void publish(LogRecord record) { warnings.add(record.getMessage()); }
            @Override public void flush() { }
            @Override public void close() { }
        };
        logger.addHandler(handler);
        try {
            ChatSprites sprites = ChatSprites.start(logger, directory.resolve("sprites.txt"));
            for (int i = 0; i < ChatSprites.MAX_KEYS + 2; i++) {
                sprites.record("minecraft:blocks|minecraft:block/test_" + i);
            }
            assertEquals(1024, sprites.keys().size());
            assertEquals(List.of("More than 1024 distinct chat sprites; further ones are not added to the pack."), warnings);
            Path file = directory.resolve("sprites.txt");
            long deadline = System.nanoTime() + 10_000_000_000L;
            while ((!Files.isRegularFile(file) || Files.readAllLines(file).size() != 1024)
                    && System.nanoTime() < deadline) Thread.sleep(20);
            assertEquals(1024, Files.readAllLines(file).size());
            sprites.close();
        } finally {
            logger.removeHandler(handler);
        }
    }
}
