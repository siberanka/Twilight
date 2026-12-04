/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler.entity;

import com.google.gson.JsonElement;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * Bedrock looks up text keys named after an entity's identifier: the hint shown while riding it
 * ({@code action.hint.exit.<identifier>}) and its name. A custom entity has neither in any vanilla language file, so the client
 * would draw the raw key. The pack supplies both for each supported Bedrock locale.
 */
public final class EntityModelLanguage {
    private static final String ENGLISH_HINT = "Sneak to dismount";
    private static final Map<String, String> HINTS = Map.ofEntries(
            Map.entry("bg_BG", "Промъкнете се, за да слезете"),
            Map.entry("cs_CZ", "Přikrčte se pro sesednutí"),
            Map.entry("da_DK", "Snig dig for at stige af"),
            Map.entry("de_DE", "Schleichen, um abzusteigen"),
            Map.entry("el_GR", "Σκύψε για να κατέβεις"),
            Map.entry("en_GB", ENGLISH_HINT),
            Map.entry("en_US", ENGLISH_HINT),
            Map.entry("es_ES", "Agáchate para desmontar"),
            Map.entry("es_MX", "Agáchate para desmontar"),
            Map.entry("fi_FI", "Hiivi poistuaksesi kyydistä"),
            Map.entry("fr_CA", "Accroupissez-vous pour descendre"),
            Map.entry("fr_FR", "Accroupissez-vous pour descendre"),
            Map.entry("hu_HU", "Lopakodj a leszálláshoz"),
            Map.entry("id_ID", "Menyelinap untuk turun"),
            Map.entry("it_IT", "Accovacciati per smontare"),
            Map.entry("ja_JP", "スニークすると降りられます"),
            Map.entry("ko_KR", "웅크려서 내리기"),
            Map.entry("nb_NO", "Snik for å gå av"),
            Map.entry("nl_NL", "Sluip om af te stappen"),
            Map.entry("pl_PL", "Skradaj się, aby zsiąść"),
            Map.entry("pt_BR", "Agache-se para desmontar"),
            Map.entry("pt_PT", "Agacha-te para desmontar"),
            Map.entry("ru_RU", "Присядьте, чтобы спешиться"),
            Map.entry("sk_SK", "Prikrčte sa, aby ste zosadli"),
            Map.entry("sv_SE", "Smyg för att kliva av"),
            Map.entry("tr_TR", "İnmek için eğil"),
            Map.entry("uk_UA", "Присядьте, щоб злізти"),
            Map.entry("zh_CN", "潜行以离开坐骑"),
            Map.entry("zh_TW", "潛行以離開坐騎"));
    private static final Pattern ID = Pattern.compile("twilight:m_[a-z0-9_]{1,53}");
    private static final Pattern LANGUAGE = Pattern.compile("texts/([a-z]{2,3}_[A-Z0-9]{2,4})\\.lang");
    private static final Pattern VALUE_CONTROLS = Pattern.compile("[\\p{Cc}\\p{Zl}\\p{Zp}]+");

    private EntityModelLanguage() {}

    /** Adds the keys of the entity models listed in {@code manifest} to the language files of {@code packFiles}. */
    public static void add(Map<String, byte[]> packFiles, JsonObject manifest) {
        Map<String, String> keys = new LinkedHashMap<>();
        if (manifest.has("models") && manifest.get("models").isJsonArray()) {
            for (JsonElement element : manifest.getAsJsonArray("models")) {
                if (!element.isJsonObject()) continue;
                JsonObject model = element.getAsJsonObject();
                if (!model.has("id") || !model.has("mode") || !"entity".equals(model.get("mode").getAsString())) continue;
                String id = model.get("id").getAsString();
                if (!ID.matcher(id).matches()) continue;
                String name = model.has("name") && !model.get("name").isJsonNull() ? model.get("name").getAsString() : id;
                name = VALUE_CONTROLS.matcher(name).replaceAll(" ").strip();
                keys.put("action.hint.exit." + id, ENGLISH_HINT);
                keys.put("entity." + id + ".name", name.isBlank() ? id : name);
            }
        }
        if (keys.isEmpty()) return;
        var locales = new TreeSet<>(HINTS.keySet());
        for (String path : packFiles.keySet()) {
            var language = LANGUAGE.matcher(path);
            if (language.matches()) locales.add(language.group(1));
        }
        JsonArray languages = new JsonArray();
        for (String locale : locales) {
            languages.add(locale);
            String path = "texts/" + locale + ".lang";
            String existing = packFiles.containsKey(path) ? new String(packFiles.get(path), StandardCharsets.UTF_8) : "";
            var existingKeys = new HashSet<String>();
            existing.lines().forEach(line -> {
                int equals = line.indexOf('=');
                if (equals >= 0) existingKeys.add(line.substring(0, equals).replace("\uFEFF", "").strip());
            });
            StringBuilder text = new StringBuilder(existing);
            if (!existing.isEmpty() && !existing.endsWith("\n") && !existing.endsWith("\r")) text.append('\n');
            for (Map.Entry<String, String> key : keys.entrySet()) {
                if (existingKeys.contains(key.getKey())) continue;
                String value = key.getKey().startsWith("action.hint.exit.") ? HINTS.getOrDefault(locale, ENGLISH_HINT) : key.getValue();
                text.append(key.getKey()).append('=').append(value).append("\t#\n");
            }
            packFiles.put(path, text.toString().getBytes(StandardCharsets.UTF_8));
        }
        packFiles.put("texts/languages.json", languages.toString().getBytes(StandardCharsets.UTF_8));
    }
}
