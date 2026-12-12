/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler;

import com.google.gson.JsonParser;
import com.siberanka.twilight.geyser.CustomSkulls;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SkullItemLanguageTest {
    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static String text(Map<String, byte[]> files, String path) {
        return new String(files.get(path), StandardCharsets.UTF_8);
    }

    @Test void noSkullsLeavesFilesUnchanged() {
        Map<String, byte[]> files = new LinkedHashMap<>();
        byte[] original = bytes("other=value");
        files.put("texts/en_US.lang", original);
        SkullItemLanguage.add(files);
        assertEquals(1, files.size());
        assertSame(original, files.get("texts/en_US.lang"));
    }

    @Test void skullsAddTurkishAndEnglishAndListThem() {
        Map<String, byte[]> files = new LinkedHashMap<>();
        files.put(CustomSkulls.PATH, bytes("{}"));
        SkullItemLanguage.add(files);
        assertEquals("item.player_head.name=Oyuncu Kafası\t#\n", text(files, "texts/tr_TR.lang"));
        assertEquals("item.player_head.name=Player Head\t#\n", text(files, "texts/en_US.lang"));
        var locales = JsonParser.parseString(text(files, "texts/languages.json")).getAsJsonArray();
        assertTrue(locales.contains(new com.google.gson.JsonPrimitive("tr_TR")));
        assertTrue(locales.contains(new com.google.gson.JsonPrimitive("en_US")));
    }

    @Test void existingKeysAndTranslationsArePreserved() {
        Map<String, byte[]> files = new LinkedHashMap<>();
        files.put(CustomSkulls.PLAYERS_PATH, bytes("{}"));
        files.put("texts/de_DE.lang", bytes("other=Andere"));
        files.put("texts/en_US.lang", bytes("item.player_head.name=Custom\t#\n"));
        SkullItemLanguage.add(files);
        assertEquals("other=Andere\nitem.player_head.name=Spielerkopf\t#\n", text(files, "texts/de_DE.lang"));
        assertEquals("item.player_head.name=Custom\t#\n", text(files, "texts/en_US.lang"));
    }

    @Test void mergesListedAndExistingLocalesInSortedOrder() {
        Map<String, byte[]> files = new LinkedHashMap<>();
        files.put(CustomSkulls.PATH, bytes("{}"));
        files.put("texts/languages.json", bytes("[\"zz_ZZ\",\"xx_YY\",\"xx_YY\"]"));
        files.put("texts/xx_YY.lang", bytes("other=Value\n"));
        files.put("texts/aa_AA.lang", bytes("other=Value\n"));
        SkullItemLanguage.add(files);
        assertEquals("other=Value\nitem.player_head.name=Player Head\t#\n", text(files, "texts/xx_YY.lang"));
        assertEquals("other=Value\nitem.player_head.name=Player Head\t#\n", text(files, "texts/aa_AA.lang"));
        var locales = JsonParser.parseString(text(files, "texts/languages.json")).getAsJsonArray();
        assertEquals(32, locales.size());
        assertEquals("aa_AA", locales.get(0).getAsString());
        assertEquals("xx_YY", locales.get(28).getAsString());
        assertEquals("zh_TW", locales.get(30).getAsString());
        assertEquals("zz_ZZ", locales.get(31).getAsString());
    }
}
