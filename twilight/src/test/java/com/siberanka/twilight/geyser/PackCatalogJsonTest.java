package com.siberanka.twilight.geyser;

import com.siberanka.twilight.source.ZipSizeFixture;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class PackCatalogJsonTest {
    @TempDir Path temp;

    @Test void nestedJsonIsBoundedIndependentlyOfBytes() throws IOException {
        Path pack = temp.resolve("test.zip");
        try (var out = new ZipOutputStream(Files.newOutputStream(pack))) {
            out.putNextEntry(new ZipEntry("catalog.json"));
            out.write(("{\"array\":" + "[".repeat(80) + "0" + "]".repeat(80) + "}").getBytes(StandardCharsets.UTF_8));
        }
        try (ZipFile zip = new ZipFile(pack.toFile())) {
            assertThrows(IOException.class, () -> PackCatalogJson.read(zip, "catalog.json", 4096));
        }
    }

    @Test void expandedByteLimitUsesTheStreamAndPermitsTheExactLimit() throws IOException {
        Path pack = temp.resolve("test.zip");
        byte[] bytes = "{\"format\":1}".getBytes(StandardCharsets.UTF_8);
        try (var out = new ZipOutputStream(Files.newOutputStream(pack))) {
            out.putNextEntry(new ZipEntry("catalog.json"));
            out.write(bytes);
        }
        ZipSizeFixture.declareExpandedSize(pack, 1);
        try (ZipFile zip = new ZipFile(pack.toFile())) {
            assertEquals(1, PackCatalogJson.read(zip, "catalog.json", bytes.length).get("format").getAsInt());
            assertNull(PackCatalogJson.read(zip, "missing.json", bytes.length));
            assertThrows(IOException.class, () -> PackCatalogJson.read(zip, "catalog.json", bytes.length - 1));
        }
    }
}
