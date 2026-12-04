/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

/**
 * The entity models of a pack ({@code twilight/entity-models.json}, written by the entity model converter): ids, the
 * Bedrock property layout, animation bits and bones. A pack is input from a backend or a file, so everything is
 * validated and bounded; a model that does not parse is left out (it stays in display mode).
 */
public final class EntityModelCatalog {
    public static final String MANIFEST = "twilight/entity-models.json";
    static final int MAX_CHARS = 16 << 20, MAX_MODELS = 4096, MAX_BONES = 4096, MAX_ANIMATIONS = 1024, MAX_PROPERTIES = 64;
    /**
     * How many models of this catalog have no usable Bedrock entity: Geyser defines entities once, when it starts, so a model
     * that is new or whose properties changed since {@code registered} was read needs a restart.
     */
    public int missingFrom(EntityModelCatalog registered, java.util.Set<String> definedIds) {
        int missing = 0;
        for (Model model : byId.values()) {
            Model known = registered.byId.get(model.id());
            if (!definedIds.contains(model.id()) || known == null || !known.properties().equals(model.properties())) missing++;
        }
        return missing;
    }

    public static final EntityModelCatalog EMPTY = new EntityModelCatalog(Map.of(), Map.of(), Set.of());
    private static final Pattern ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    private static final Pattern TAG = Pattern.compile("^(hi|h|p|sp|tag|mtag|ptag|g|l|b|ob|ih|ir|il|seg|segf|tl|tlf)(\\[[^\\]]*\\])?_");

    public record Prop(String name, boolean decimal, double min, double max, double def) {}
    public record Anim(String name, int index, String property, int bit, boolean loop, double length) {}
    /** @param pivot hitbox/shadow/seat/name-tag position (Blockbench units), null for drawn bones */
    public record Bone(String name, String id, int parent, String kind, int bit, boolean visible, int[] bits, float[] pivot, float[] size) {}

    /** @param key the source file's name without folders or extension, lower case: ModelEngine's and BetterModel's model id */
    public record Model(String id, String source, String key, String name, List<Prop> properties, List<Anim> animations, List<Bone> bones) {
        public Bone bone(String boneId) {
            for (Bone b : bones) if (b.id.equals(boneId)) return b;
            return null;
        }

        public Bone first(String kind) {
            for (Bone b : bones) if (b.kind.equals(kind)) return b;
            return null;
        }

        public Prop property(String name) {
            for (Prop p : properties) if (p.name.equals(name)) return p;
            return null;
        }

        public int visibilityInts() {
            int n = 0;
            for (Prop p : properties) if (p.name.matches("twilight:b\\d+")) n++;
            return n;
        }
    }

    private final Map<String, Model> byId;
    private final Map<String, List<Model>> byKey;
    private final Set<String> listed;

    private EntityModelCatalog(Map<String, Model> byId, Map<String, List<Model>> byKey, Set<String> listed) {
        this.byId = byId;
        this.byKey = byKey;
        this.listed = listed;
    }

    /** Every model source the manifest lists, entity or display (what a later build does not need to convert again). */
    public Set<String> listedSources() { return listed; }

    /** This catalog with the models of {@code newer} added; for an id both have, the newer one wins. */
    public EntityModelCatalog with(EntityModelCatalog newer) {
        Map<String, Model> models = new LinkedHashMap<>(byId);
        models.putAll(newer.byId);
        Map<String, List<Model>> keys = new LinkedHashMap<>();
        for (Model model : models.values()) keys.computeIfAbsent(model.key(), k -> new ArrayList<>()).add(model);
        Set<String> all = new java.util.LinkedHashSet<>(listed);
        all.addAll(newer.listed);
        return new EntityModelCatalog(Map.copyOf(models), Map.copyOf(keys), Set.copyOf(all));
    }

    public boolean isEmpty() { return byId.isEmpty(); }
    public Map<String, Model> models() { return byId; }
    public Model byId(String id) { return byId.get(id); }

    /** The models whose source file has this name (a provider id is unique per provider, so usually one). */
    public List<Model> byKey(String key) { return byKey.getOrDefault(key == null ? "" : key.toLowerCase(Locale.ROOT), List.of()); }

    /** A bone's name without its behaviour tag ({@code h_head} -> {@code head}), as ModelEngine names it. */
    public static String boneId(String name) {
        return TAG.matcher(name.toLowerCase(Locale.ROOT)).replaceFirst("");
    }

    public static EntityModelCatalog read(Path pack) throws IOException {
        if (pack == null || !Files.isRegularFile(pack)) return EMPTY;
        try (ZipFile zip = new ZipFile(pack.toFile())) {
            var entry = zip.getEntry(MANIFEST);
            if (entry == null) return EMPTY;
            if (entry.getSize() > MAX_CHARS) throw new IOException("Entity model manifest exceeds size limit");
            try (Reader reader = new InputStreamReader(zip.getInputStream(entry), StandardCharsets.UTF_8)) {
                StringBuilder text = new StringBuilder();
                char[] buffer = new char[8192];
                for (int read; (read = reader.read(buffer)) >= 0;) {
                    text.append(buffer, 0, read);
                    if (text.length() > MAX_CHARS) throw new IOException("Entity model manifest exceeds size limit");
                }
                return parse(text.toString());
            }
        }
    }

    public static EntityModelCatalog parse(String json) throws IOException {
        Map<String, Model> models = new LinkedHashMap<>();
        Map<String, List<Model>> keys = new LinkedHashMap<>();
        Set<String> listed = new java.util.LinkedHashSet<>();
        try {
            JsonArray array = JsonParser.parseString(json).getAsJsonObject().getAsJsonArray("models");
            for (JsonElement element : array) {
                if (models.size() >= MAX_MODELS) break;
                JsonObject o = element.getAsJsonObject();
                if (string(o, "source") != null && listed.size() < MAX_MODELS * 4) listed.add(string(o, "source"));
                if (!"entity".equals(string(o, "mode"))) continue;
                Model model = model(o);
                if (model == null || models.containsKey(model.id)) continue;
                models.put(model.id, model);
                keys.computeIfAbsent(model.key, k -> new ArrayList<>()).add(model);
            }
        } catch (RuntimeException malformed) {
            throw new IOException("Malformed entity model manifest: " + malformed.getMessage(), malformed);
        }
        return new EntityModelCatalog(Map.copyOf(models), Map.copyOf(keys), Set.copyOf(listed));
    }

    private static Model model(JsonObject o) {
        String id = string(o, "id"), source = string(o, "source");
        if (id == null || !ID.matcher(id).matches() || source == null) return null;
        List<Prop> props = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("properties")) {
            JsonObject p = e.getAsJsonObject();
            String name = string(p, "name");
            if (name == null || !ID.matcher(name).matches() || props.size() >= MAX_PROPERTIES) return null;
            props.add(new Prop(name, "float".equals(string(p, "type")), p.get("min").getAsDouble(), p.get("max").getAsDouble(), p.get("default").getAsDouble()));
        }
        List<Anim> anims = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("animations")) {
            JsonObject a = e.getAsJsonObject();
            if (a.has("dropped") || !a.has("property") || anims.size() >= MAX_ANIMATIONS) continue;
            anims.add(new Anim(string(a, "name"), a.get("index").getAsInt(), string(a, "property"), a.get("bit").getAsInt(),
                    a.get("loop").getAsBoolean(), a.get("length").getAsDouble()));
        }
        List<Bone> bones = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("bones")) {
            JsonObject b = e.getAsJsonObject();
            if (bones.size() >= MAX_BONES) return null;
            String name = string(b, "name");
            JsonArray below = b.getAsJsonArray("bits");
            int[] bits = new int[below.size()];
            for (int i = 0; i < bits.length; i++) bits[i] = below.get(i).getAsInt();
            bones.add(new Bone(name, boneId(name), b.get("parent").getAsInt(), string(b, "kind"), b.get("bit").getAsInt(),
                    !b.has("visible") || b.get("visible").getAsBoolean(), bits, floats(b, "pivot"), floats(b, "size")));
        }
        String stem = source.substring(source.lastIndexOf('/') + 1);
        int dot = stem.lastIndexOf('.');
        if (dot > 0) stem = stem.substring(0, dot);
        return new Model(id, source, stem.toLowerCase(Locale.ROOT), string(o, "name"), List.copyOf(props), List.copyOf(anims), List.copyOf(bones));
    }

    private static float[] floats(JsonObject o, String key) {
        if (!o.has(key)) return null;
        JsonArray a = o.getAsJsonArray(key);
        float[] v = new float[a.size()];
        for (int i = 0; i < v.length; i++) v[i] = a.get(i).getAsFloat();
        return v;
    }

    private static String string(JsonObject o, String key) {
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : null;
    }
}
