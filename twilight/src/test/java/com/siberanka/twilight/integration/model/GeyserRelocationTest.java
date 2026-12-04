package com.siberanka.twilight.integration.model;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Geyser's platform jars (Spigot, Velocity, BungeeCord) relocate fastutil, so a method with a fastutil type in its
 * signature, such as {@code EntityCache.getEntitiesUnsafe()}, throws NoSuchMethodError when called from a plugin
 * compiled against Geyser's core classes. The model bridge must not call such methods.
 */
class GeyserRelocationTest {
    @Test void sharedProtocolClassesNeverCallGeyserMethodsWithFastutilTypes() throws Exception {
        Path classes = Path.of(EntityModelBridge.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        var offenders = new ArrayList<String>();
        try (var files = Files.walk(classes)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".class")).toList()) {
                String content = new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1);
                if (content.contains("getEntitiesUnsafe") || content.contains("it/unimi/dsi/fastutil/")) {
                    offenders.add(classes.relativize(file).toString());
                }
            }
        }
        assertTrue(offenders.isEmpty(), "refer to relocated Geyser types: " + offenders);
    }
}
