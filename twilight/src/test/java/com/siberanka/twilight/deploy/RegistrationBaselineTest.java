/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.deploy;

import com.siberanka.twilight.config.TwilightConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegistrationBaselineTest {
    @Test
    void publishedMappingsBecomeTheBaselineForAnIdenticalDeployment(@TempDir Path root) throws Exception {
        Files.createDirectories(root.resolve("plugins/Geyser-Spigot/packs"));
        Path data = Files.createDirectories(root.resolve("plugins/Twilight"));
        Path output = Files.createDirectories(data.resolve("build/current/custom_mappings"));
        Files.writeString(output.resolve("geyser_item_mappings.json"), "new-items");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(output.getParent().resolve("pack.zip")))) {
            zip.putNextEntry(new ZipEntry("test.txt"));
            zip.write(1);
            zip.closeEntry();
        }
        TwilightConfig config = new TwilightConfig(false, true, false, true, 40, 100, 10_000_000, 1000,
                true, true, List.of(), "auto", false, false, 3);
        GeyserDeploymentService service = new GeyserDeploymentService(root, data, config);
        assertTrue(service.deploy(output.getParent()).restartRequired());
        service.registered(service.registrationState());
        assertFalse(service.deploy(output.getParent()).restartRequired());
        assertEquals("new-items", Files.readString(root.resolve("plugins/Geyser-Spigot/custom_mappings/twilight_item_mappings.json")));
    }
}
