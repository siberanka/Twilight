/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler.entity;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class EntityModelLanguageTest {
    private static final String MANIFEST = "{\"models\":[{\"id\":\"twilight:m_a1\",\"name\":\"Bear\",\"mode\":\"entity\"},"
            + "{\"id\":\"twilight:m_b2\",\"name\":\"Fish\",\"mode\":\"display\"}]}";

    private static String text(Map<String, byte[]> files, String path) {
        return new String(files.get(path), StandardCharsets.UTF_8);
    }

    @Test void everyEntityModelGetsAnExitHintAndAName() {
        Map<String, byte[]> files = new LinkedHashMap<>();
        EntityModelLanguage.add(files, JsonParser.parseString(MANIFEST).getAsJsonObject());
        String english = text(files, "texts/en_US.lang");
        assertTrue(english.contains("action.hint.exit.twilight:m_a1=Sneak to dismount\t#\n"));
        assertTrue(english.contains("entity.twilight:m_a1.name=Bear\t#\n"));
        assertFalse(english.contains("m_b2"), "display models are not entities");
    }

    @Test void existingLanguageFilesKeepTheirKeysAndGetTheEntityKeys() {
        Map<String, byte[]> files = new LinkedHashMap<>();
        files.put("texts/tr_TR.lang", "menu.title=Ba\u015flik\t#\n".getBytes(StandardCharsets.UTF_8));
        files.put("textures/item_texture.json", new byte[]{1});
        EntityModelLanguage.add(files, JsonParser.parseString(MANIFEST).getAsJsonObject());
        assertTrue(text(files, "texts/tr_TR.lang").startsWith("menu.title=Ba\u015flik\t#\n"));
        assertTrue(text(files, "texts/tr_TR.lang").contains("action.hint.exit.twilight:m_a1="));
        assertTrue(files.containsKey("texts/en_US.lang"));
        assertArrayEquals(new byte[]{1}, files.get("textures/item_texture.json"));
    }

    @Test void aKeyThatIsAlreadyThereIsNotRepeatedAndNoModelsChangeNothing() {
        Map<String, byte[]> files = new LinkedHashMap<>();
        files.put("texts/en_US.lang", "action.hint.exit.twilight:m_a1=Custom\t#".getBytes(StandardCharsets.UTF_8));
        EntityModelLanguage.add(files, JsonParser.parseString(MANIFEST).getAsJsonObject());
        String merged = text(files, "texts/en_US.lang");
        assertEquals(merged.indexOf("action.hint.exit.twilight:m_a1="), merged.lastIndexOf("action.hint.exit.twilight:m_a1="));
        Map<String, byte[]> none = new LinkedHashMap<>();
        EntityModelLanguage.add(none, JsonParser.parseString("{\"models\":[]}").getAsJsonObject());
        assertTrue(none.isEmpty());
    }

    @Test void declaresAllSupportedLocalesAndPreservesExistingKeysAcrossLineEndings() {
        Map<String, byte[]> files = new LinkedHashMap<>();
        files.put("texts/tr_TR.lang", "\uFEFFentity.twilight:m_a1.name=Ayi\t#\rother.key=Other\r".getBytes(StandardCharsets.UTF_8));
        EntityModelLanguage.add(files, JsonParser.parseString(MANIFEST).getAsJsonObject());
        var locales = JsonParser.parseString(text(files, "texts/languages.json")).getAsJsonArray();
        assertEquals(29, locales.size());
        for (var locale : locales) {
            assertTrue(text(files, "texts/" + locale.getAsString() + ".lang").contains("action.hint.exit.twilight:m_a1="));
        }
        String turkish = text(files, "texts/tr_TR.lang");
        assertEquals(turkish.indexOf("entity.twilight:m_a1.name="), turkish.lastIndexOf("entity.twilight:m_a1.name="));
    }

    @Test void aModelNameCannotTerminateItsValueOrInsertAnotherKey() {
        Map<String, byte[]> files = new LinkedHashMap<>();
        var manifest = JsonParser.parseString(MANIFEST).getAsJsonObject();
        manifest.getAsJsonArray("models").get(0).getAsJsonObject().addProperty("name", "Bear\r\nother.key=Title\t# suffix");
        EntityModelLanguage.add(files, manifest);
        String english = text(files, "texts/en_US.lang");
        assertTrue(english.contains("entity.twilight:m_a1.name=Bear other.key=Title # suffix\t#\n"));
        assertEquals(2, english.lines().count());
    }
}
