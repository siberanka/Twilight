/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.siberanka.twilight.geyser.CustomSkulls;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * Geyser names the item of every custom skull {@code item.player_head.name}, a key Bedrock does not define, so an
 * unnamed head would show the raw key. When the pack registers skulls, its language files define that key.
 */
final class SkullItemLanguage {
    private static final String KEY = "item.player_head.name";
    private static final String ENGLISH = "Player Head";
    private static final Pattern LANGUAGE = Pattern.compile("texts/([a-z]{2,3}_[A-Z0-9]{2,4})\\.lang");
    private static final Pattern LOCALE = Pattern.compile("[a-z]{2,3}_[A-Z0-9]{2,4}");
    private static final Map<String, String> NAMES = Map.ofEntries(
            Map.entry("bg_BG", "Глава на играч"), Map.entry("cs_CZ", "Hlava hráče"),
            Map.entry("da_DK", "Spillerhoved"), Map.entry("de_DE", "Spielerkopf"),
            Map.entry("el_GR", "Κεφάλι παίκτη"), Map.entry("en_GB", ENGLISH),
            Map.entry("en_US", ENGLISH), Map.entry("es_ES", "Cabeza de jugador"),
            Map.entry("es_MX", "Cabeza de jugador"), Map.entry("fi_FI", "Pelaajan pää"),
            Map.entry("fr_CA", "Tête de joueur"), Map.entry("fr_FR", "Tête de joueur"),
            Map.entry("hu_HU", "Játékosfej"), Map.entry("id_ID", "Kepala Pemain"),
            Map.entry("it_IT", "Testa di giocatore"), Map.entry("ja_JP", "プレイヤーの頭"),
            Map.entry("ko_KR", "플레이어 머리"), Map.entry("nb_NO", "Spillerhode"),
            Map.entry("nl_NL", "Spelershoofd"), Map.entry("pl_PL", "Głowa gracza"),
            Map.entry("pt_BR", "Cabeça de Jogador"), Map.entry("pt_PT", "Cabeça de jogador"),
            Map.entry("ru_RU", "Голова игрока"), Map.entry("sk_SK", "Hlava hráča"),
            Map.entry("sv_SE", "Spelarhuvud"), Map.entry("tr_TR", "Oyuncu Kafası"),
            Map.entry("uk_UA", "Голова гравця"), Map.entry("zh_CN", "玩家的头"),
            Map.entry("zh_TW", "玩家頭顱"));

    private SkullItemLanguage() {}

    static void add(Map<String, byte[]> packFiles) {
        if (!packFiles.containsKey(CustomSkulls.PATH) && !packFiles.containsKey(CustomSkulls.PLAYERS_PATH)) return;
        var locales = new TreeSet<>(NAMES.keySet());
        for (String path : packFiles.keySet()) {
            var match = LANGUAGE.matcher(path);
            if (match.matches()) locales.add(match.group(1));
        }
        byte[] previous = packFiles.get("texts/languages.json");
        if (previous != null) {
            try {
                JsonElement listed = JsonParser.parseString(new String(previous, StandardCharsets.UTF_8));
                if (listed.isJsonArray()) for (JsonElement locale : listed.getAsJsonArray()) {
                    if (locale.isJsonPrimitive() && LOCALE.matcher(locale.getAsString()).matches()) locales.add(locale.getAsString());
                }
            } catch (RuntimeException unreadable) {
                // An unreadable language list is replaced by the locales found here.
            }
        }
        JsonArray languages = new JsonArray();
        for (String locale : locales) {
            languages.add(locale);
            String path = "texts/" + locale + ".lang";
            byte[] bytes = packFiles.get(path);
            String existing = bytes == null ? "" : new String(bytes, StandardCharsets.UTF_8);
            boolean defined = existing.lines().anyMatch(line -> {
                int equals = line.indexOf('=');
                return equals >= 0 && KEY.equals(line.substring(0, equals).replace("\uFEFF", "").strip());
            });
            if (defined) continue;
            String separator = !existing.isEmpty() && !existing.endsWith("\n") && !existing.endsWith("\r") ? "\n" : "";
            String text = existing + separator + KEY + "=" + NAMES.getOrDefault(locale, ENGLISH) + "\t#\n";
            packFiles.put(path, text.getBytes(StandardCharsets.UTF_8));
        }
        packFiles.put("texts/languages.json", languages.toString().getBytes(StandardCharsets.UTF_8));
    }
}
