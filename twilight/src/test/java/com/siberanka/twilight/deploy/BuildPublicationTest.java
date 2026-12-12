/*
 * Copyright (c) 2026 siberanka.
 * Licensed under the Twilight License (PolyForm Noncommercial 1.0.0 with additional terms); see LICENSE.
 */
package com.siberanka.twilight.deploy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class BuildPublicationTest {
    @TempDir Path root;

    private Path build(String name, String text) throws IOException {
        Path path = Files.createDirectories(root.resolve(name));
        Files.writeString(path.resolve("a.txt"), text);
        return path;
    }

    @Test void publishReplacesCurrentAndRemovesPrevious() throws Exception {
        Path current = build("current", "old");
        Path staging = build(".staging", "new");
        BuildPublication.publish(staging, current);
        assertEquals("new", Files.readString(current.resolve("a.txt")));
        assertFalse(Files.exists(root.resolve("previous")));
        assertFalse(Files.exists(staging));
    }

    @Test void publishWithoutCurrentWorks() throws Exception {
        Path staging = build(".staging", "new");
        Path current = root.resolve("current");
        BuildPublication.publish(staging, current);
        assertEquals("new", Files.readString(current.resolve("a.txt")));
    }

    @Test void recoverRestoresPreviousWhenCurrentIsMissing() throws Exception {
        build("previous", "old");
        Path current = root.resolve("current");
        BuildPublication.recover(current);
        assertEquals("old", Files.readString(current.resolve("a.txt")));
        assertFalse(Files.exists(root.resolve("previous")));
    }

    @Test void recoverDropsPreviousWhenCurrentExists() throws Exception {
        Path current = build("current", "new");
        build("previous", "old");
        BuildPublication.recover(current);
        assertEquals("new", Files.readString(current.resolve("a.txt")));
        assertFalse(Files.exists(root.resolve("previous")));
    }

    @Test void publishRejectsMissingStagingAndKeepsCurrent() throws Exception {
        Path current = build("current", "old");
        assertThrows(IOException.class, () -> BuildPublication.publish(root.resolve(".staging"), current));
        assertEquals("old", Files.readString(current.resolve("a.txt")));
    }

    @Test void recoverRejectsSymbolicLinksInPrevious() throws Exception {
        Path current = build("current", "new");
        Path previous = Files.createDirectories(root.resolve("previous"));
        Path outside = Files.writeString(root.resolve("outside.txt"), "outside");
        try {
            Files.createSymbolicLink(previous.resolve("link"), outside);
        } catch (IOException | UnsupportedOperationException | SecurityException unavailable) {
            org.junit.jupiter.api.Assumptions.assumeTrue(false, "symbolic links unavailable");
        }
        assertThrows(IOException.class, () -> BuildPublication.recover(current));
        assertTrue(Files.exists(outside));
    }
}
