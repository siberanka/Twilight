/*
 * Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE.
 */
package com.siberanka.twilight.integration.proxy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.*;

class PackTransferSnapshotTest {
    @TempDir Path root;

    @Test
    void copiesExactBytesAndNamesTheFileBySha256() throws IOException {
        Path source = Files.write(root.resolve("source"), "abc".getBytes(StandardCharsets.UTF_8));
        PackTransferSnapshot snapshot = PackTransferSnapshot.create(source, root.resolve("snapshots"));
        String hash = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
        assertEquals(hash + ".mcpack", snapshot.path.getFileName().toString());
        assertEquals(3, snapshot.size);
        assertArrayEquals("abc".getBytes(StandardCharsets.UTF_8), Files.readAllBytes(snapshot.path));
        assertArrayEquals(HexFormat.of().parseHex(hash), snapshot.sha256());
    }

    @Test
    void chunksAndReadsLastPartialChunk() throws IOException {
        byte[] bytes = new byte[30001];
        for (int i = 0; i < bytes.length; i++) bytes[i] = (byte) (i % 251);
        PackTransferSnapshot snapshot = PackTransferSnapshot.create(Files.write(root.resolve("source"), bytes), root.resolve("snapshots"));
        byte[] buffer = new byte[30000];
        assertEquals(2, snapshot.chunks());
        assertEquals(30000, snapshot.read(0, buffer));
        assertEquals((byte) (29999 % 251), buffer[29999]);
        assertEquals(1, snapshot.read(1, buffer));
        assertEquals((byte) (30000 % 251), buffer[0]);
        assertThrows(IllegalArgumentException.class, () -> snapshot.read(2, buffer));
        assertThrows(IllegalArgumentException.class, () -> snapshot.read(-1, buffer));
        assertThrows(IllegalArgumentException.class, () -> snapshot.read(0, new byte[29999]));
    }

    @Test
    void emptySourceHasNoChunks() throws IOException {
        PackTransferSnapshot snapshot = PackTransferSnapshot.create(Files.write(root.resolve("source"), new byte[0]), root.resolve("snapshots"));
        assertEquals(0, snapshot.chunks());
        assertEquals(0, snapshot.size);
    }

    @Test
    void replacingTheSourceDoesNotChangeTheSnapshot() throws IOException {
        Path source = Files.write(root.resolve("source"), "first".getBytes(StandardCharsets.UTF_8));
        PackTransferSnapshot snapshot = PackTransferSnapshot.create(source, root.resolve("snapshots"));
        Files.write(source, "secon".getBytes(StandardCharsets.UTF_8));
        Files.setLastModifiedTime(source, FileTime.fromMillis(snapshot.sourceModified.toMillis() + 5000));
        byte[] buffer = new byte[30000];
        assertEquals(5, snapshot.read(0, buffer));
        assertArrayEquals("first".getBytes(StandardCharsets.UTF_8), java.util.Arrays.copyOf(buffer, 5));
        assertFalse(snapshot.matches(source));
    }

    @Test
    void truncatedSnapshotFileIsReported() throws IOException {
        PackTransferSnapshot snapshot = PackTransferSnapshot.create(Files.write(root.resolve("source"), new byte[10]), root.resolve("snapshots"));
        Files.write(snapshot.path, new byte[5]);
        IOException error = assertThrows(IOException.class, () -> snapshot.read(0, new byte[30000]));
        assertTrue(error.getMessage().contains("truncated"));
    }

    @Test
    void deleteRemovesTheFile() throws IOException {
        PackTransferSnapshot snapshot = PackTransferSnapshot.create(Files.write(root.resolve("source"), new byte[1]), root.resolve("snapshots"));
        snapshot.delete();
        assertFalse(Files.exists(snapshot.path));
        assertDoesNotThrow(snapshot::delete);
    }

    @Test
    void failedCopyLeavesNoTemporaryFile() throws IOException {
        Path directory = Files.createDirectory(root.resolve("snapshots"));
        assertThrows(IOException.class, () -> PackTransferSnapshot.create(root.resolve("missing"), directory));
        try (var files = Files.list(directory)) {
            assertFalse(files.anyMatch(path -> path.getFileName().toString().endsWith(".tmp")));
        }
    }
}
