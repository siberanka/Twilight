/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class DatapackCorpusAuditTest {
    @TempDir
    Path temp;

    @Test
    void appliesOverlay() throws Exception {
        Path corpus = Files.createDirectory(temp.resolve("corpus"));
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(corpus.resolve("a.zip")))) {
            entry(zip, "pack.mcmeta", "{\"pack\":{\"pack_format\":48},\"overlays\":{\"entries\":[{\"directory\":\"ov\",\"formats\":[48,48]}]}}");
            entry(zip, "data/demo/function/a.mcfunction", "say base");
            entry(zip, "ov/data/demo/function/a.mcfunction", "give @s stick[item_model=\"demo:ov\"]");
        }
        Path output = temp.resolve("report.json");
        DatapackCorpusAuditMain.main(new String[] {output.toString(), corpus.toString(), "48"});
        JsonObject report = JsonParser.parseString(Files.readString(output)).getAsJsonObject();
        JsonObject pack = report.getAsJsonArray("packs").get(0).getAsJsonObject();
        assertEquals(1, pack.get("activeOverlays").getAsInt());
        assertEquals(1, pack.getAsJsonArray("models").size());
        assertEquals("demo:ov", pack.getAsJsonArray("models").get(0).getAsString());
        assertEquals(1, report.getAsJsonObject("totals").get("activeOverlays").getAsInt());
        DatapackCorpusAuditMain.main(new String[] {output.toString(), corpus.toString(), "47"});
        JsonObject inactive = JsonParser.parseString(Files.readString(output)).getAsJsonObject()
                .getAsJsonArray("packs").get(0).getAsJsonObject();
        assertEquals(0, inactive.get("activeOverlays").getAsInt());
        assertEquals(0, inactive.getAsJsonArray("models").size());
    }

    @Test
    void reportsCorpus() throws Exception {
        Path corpus = Files.createDirectory(temp.resolve("corpus"));
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(corpus.resolve("a.zip")))) {
            entry(zip, "pack.mcmeta", "{\"pack\":{\"pack_format\":48,\"description\":\"\"}}");
            entry(zip, "data/demo/function/a.mcfunction", "give @s stick[item_model=\"demo:wand\"]");
        }
        Path inner = corpus.resolve("b/inner");
        Files.createDirectories(inner.resolve("data/x/function"));
        Files.writeString(inner.resolve("pack.mcmeta"), "{\"pack\":{\"min_format\":[61,0]}}");
        Files.writeString(inner.resolve("data/x/function/m.mcfunction"), "$say $(v)");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(corpus.resolve("c.zip")))) {
            entry(zip, "../evil.mcfunction", "bad");
        }
        Path output = temp.resolve("report.json");
        DatapackCorpusAuditMain.main(new String[] {output.toString(), corpus.toString()});
        JsonObject report = JsonParser.parseString(Files.readString(output)).getAsJsonObject();
        JsonArray packs = report.getAsJsonArray("packs");
        assertEquals(3, packs.size());
        JsonObject a = packs.get(0).getAsJsonObject();
        assertEquals("a.zip", a.get("name").getAsString());
        assertEquals(48, a.get("packFormat").getAsInt());
        assertEquals(1, a.get("items").getAsInt());
        assertEquals(1, a.get("distinctModels").getAsInt());
        assertEquals(1, a.getAsJsonArray("models").size());
        assertEquals("demo:wand", a.getAsJsonArray("models").get(0).getAsString());
        JsonObject b = packs.get(1).getAsJsonObject();
        assertEquals("b", b.get("name").getAsString());
        assertEquals(61, b.get("packFormat").getAsInt());
        assertEquals(1, b.getAsJsonObject("problemKinds").get("dynamic macro").getAsInt());
        JsonObject c = packs.get(2).getAsJsonObject();
        assertEquals("c.zip", c.get("name").getAsString());
        assertFalse(c.get("error").isJsonNull());
        assertEquals(1, report.getAsJsonObject("totals").get("items").getAsInt());
    }

    private static void entry(ZipOutputStream zip, String name, String value) throws Exception {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(value.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
