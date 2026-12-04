/*
 * Copyright (c) 2026 siberanka.
 * Licensed under the Twilight License (PolyForm Noncommercial 1.0.0 with additional terms); see LICENSE.
 */
package com.siberanka.twilight.proxy;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.siberanka.twilight.integration.model.EntityModelCatalog;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The entity definitions the proxy's Geyser registers once, when it starts, for every backend: the union of the models in the
 * backends' packs. A model id is {@code twilight:m_<hash of source path and property layout>}, so two backends whose blueprints
 * differ never share an id; if two packs still list one id with different Bedrock properties (a hash collision, a hand edited
 * pack), the id is dropped for both, because Geyser keeps one property layout per entity id and either server would show the
 * other one's bones wrong. The pool is persisted ({@link #FILE}), so a restart registers the same definitions without opening
 * every pack, and a change after Geyser started is a restart request, as for custom items.
 */
final class ModelPool {
    /** The persisted pool in the plugin's data folder. */
    static final String FILE = "entity-model-pool.json";
    private static final int MAX_BYTES = 16 << 20;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /**
     * @param catalog   the definitions to register (conflicting ids left out)
     * @param byServer  each server's ids that are in {@code catalog}
     * @param conflicts ids two servers describe differently
     */
    record Merged(EntityModelCatalog catalog, Map<String, Set<String>> byServer, List<String> conflicts) {
        static final Merged EMPTY = new Merged(EntityModelCatalog.EMPTY, Map.of(), List.of());

        /** Changes whenever the registered definitions would: ids and property layouts. */
        String signature() {
            return signatureOf(catalog);
        }
    }

    private ModelPool() {}

    /**
     * Whether the definitions Geyser registered differ from what the servers' packs describe now. Definitions are registered once,
     * when Geyser starts, so a difference is a restart request; before Geyser asked for them ({@code evaluating} false) the next
     * start simply reads the new pool.
     */
    static boolean restartNeeded(String registeredSignature, Merged now, boolean evaluating) {
        return evaluating && !now.signature().equals(registeredSignature);
    }

    static Merged merge(Map<String, EntityModelCatalog> servers) {
        Map<String, EntityModelCatalog.Model> models = new TreeMap<>();
        Map<String, String> layouts = new LinkedHashMap<>();
        Set<String> dropped = new TreeSet<>();
        Map<String, Set<String>> ids = new TreeMap<>();
        for (Map.Entry<String, EntityModelCatalog> server : new TreeMap<>(servers).entrySet()) {
            for (EntityModelCatalog.Model model : server.getValue().models().values()) {
                String layout = layout(model);
                String known = layouts.putIfAbsent(model.id(), layout);
                if (known != null && !known.equals(layout)) dropped.add(model.id());
                models.putIfAbsent(model.id(), model);
                ids.computeIfAbsent(server.getKey(), s -> new TreeSet<>()).add(model.id());
            }
        }
        List<EntityModelCatalog.Model> kept = new ArrayList<>();
        for (EntityModelCatalog.Model model : models.values()) if (!dropped.contains(model.id())) kept.add(model);
        EntityModelCatalog catalog = EntityModelCatalog.definitions(kept);
        Map<String, Set<String>> byServer = new TreeMap<>();
        ids.forEach((server, set) -> {
            Set<String> own = new TreeSet<>(set);
            own.retainAll(catalog.models().keySet());
            byServer.put(server, Set.copyOf(own));
        });
        return new Merged(catalog, byServer, List.copyOf(dropped));
    }

    /** Ids and property layouts, in a stable order. */
    static String signatureOf(EntityModelCatalog catalog) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (EntityModelCatalog.Model model : new TreeMap<>(catalog.models()).values()) {
                digest.update((model.id() + "=" + layout(model) + "\n").getBytes(StandardCharsets.UTF_8));
            }
            byte[] sum = digest.digest();
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < 8; i++) out.append(String.format("%02x", sum[i]));
            return out.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static String layout(EntityModelCatalog.Model model) {
        StringBuilder out = new StringBuilder();
        for (EntityModelCatalog.Prop p : model.properties()) {
            out.append(p.name()).append(p.decimal() ? ":f:" : ":i:").append(p.min()).append(':').append(p.max()).append(':').append(p.def()).append(';');
        }
        return out.toString();
    }

    static String json(List<EntityModelCatalog.Model> models) {
        JsonObject root = new JsonObject();
        root.addProperty("version", 1);
        JsonArray array = new JsonArray();
        for (EntityModelCatalog.Model model : models) {
            JsonObject o = new JsonObject();
            o.addProperty("id", model.id());
            o.addProperty("source", "pool");
            o.addProperty("name", model.name() == null ? model.id() : model.name());
            o.addProperty("mode", "entity");
            JsonArray props = new JsonArray();
            for (EntityModelCatalog.Prop p : model.properties()) {
                JsonObject j = new JsonObject();
                j.addProperty("name", p.name());
                j.addProperty("type", p.decimal() ? "float" : "int");
                j.addProperty("min", p.min());
                j.addProperty("max", p.max());
                j.addProperty("default", p.def());
                props.add(j);
            }
            o.add("properties", props);
            o.add("animations", new JsonArray());
            o.add("bones", new JsonArray());
            array.add(o);
        }
        root.add("models", array);
        return GSON.toJson(root);
    }

    /** Writes the pool atomically; returns whether the file changed. */
    static boolean write(Path file, EntityModelCatalog catalog) throws IOException {
        byte[] bytes = (json(new ArrayList<>(new TreeMap<>(catalog.models()).values())) + "\n").getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_BYTES) throw new IOException("Entity model pool exceeds size limit");
        if (Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) && Files.size(file) == bytes.length) {
            try (var input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
                if (Arrays.equals(input.readNBytes(bytes.length + 1), bytes)) return false;
            }
        }
        Path parent = file.toAbsolutePath().getParent();
        Files.createDirectories(parent);
        Path temporary = Files.createTempFile(parent, file.getFileName() + ".", ".tmp");
        try {
            Files.write(temporary, bytes, LinkOption.NOFOLLOW_LINKS);
            try {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
        return true;
    }

    /** The persisted pool; empty when there is none or it is unreadable. */
    static EntityModelCatalog read(Path file) {
        try {
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > MAX_BYTES) return EntityModelCatalog.EMPTY;
            try (var input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
                byte[] bytes = input.readNBytes(MAX_BYTES + 1);
                if (bytes.length > MAX_BYTES) return EntityModelCatalog.EMPTY;
                return EntityModelCatalog.parse(new String(bytes, StandardCharsets.UTF_8));
            }
        } catch (IOException | RuntimeException unreadable) {
            return EntityModelCatalog.EMPTY;
        }
    }
}
