/*
 * Copyright (c) 2026 siberanka.
 * Licensed under the Twilight License (PolyForm Noncommercial 1.0.0 with additional terms); see LICENSE.
 */
package com.siberanka.twilight.deploy;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;

/** Publishes builds and repairs interrupted publication. */
public final class BuildPublication {
    private BuildPublication() {}

    /** Restores or removes a previous build left by publication. */
    public static void recover(Path current) throws IOException {
        Path previous = current.resolveSibling("previous");
        if (!Files.exists(previous)) return;
        if (!Files.exists(current)) {
            move(previous, current);
            return;
        }
        deleteTree(previous);
    }

    /** Publishes a finished staging directory, restoring the previous build on failure. */
    public static void publish(Path staging, Path current) throws IOException {
        if (Files.isSymbolicLink(staging) || !Files.isDirectory(staging)) throw new IOException("Invalid staging directory: " + staging);
        recover(current);
        Path previous = current.resolveSibling("previous");
        if (Files.exists(current)) move(current, previous);
        try {
            move(staging, current);
        } catch (IOException failure) {
            if (Files.exists(previous) && !Files.exists(current)) {
                try {
                    move(previous, current);
                } catch (IOException restoreFailure) {
                    failure.addSuppressed(restoreFailure);
                }
            }
            throw failure;
        }
        try {
            deleteTree(previous);
        } catch (IOException ignored) {
            // The next recovery removes a previous build that could not be deleted.
        }
    }

    private static void move(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException unsupported) {
            Files.move(source, target);
        }
    }

    private static void deleteTree(Path path) throws IOException {
        if (!Files.exists(path)) return;
        try (var stream = Files.walk(path)) {
            for (Path entry : stream.sorted(Comparator.reverseOrder()).toList()) {
                if (Files.isSymbolicLink(entry)) throw new IOException("Symbolic build path rejected: " + entry);
                Files.deleteIfExists(entry);
            }
        }
    }
}
