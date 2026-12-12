/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.source;

import com.google.gson.*;
import java.io.IOException;
import java.util.*;

/** Selects pack overlays in declaration order, independent of ZIP/filesystem order. */
final class PackOverlays {
    static final class MetadataException extends IOException {
        MetadataException(String message) { super(message); }
    }

    private final String prefix;
    private final List<String> active;
    private final boolean declared;

    private PackOverlays(String prefix, List<String> active, boolean declared) {
        this.prefix = prefix;
        this.active = active;
        this.declared = declared;
    }

    static PackOverlays read(Map<String, ResourceIndex.Asset> entries, ResourceIndex.PackFormatSupplier format, ContentSource.Kind kind) throws IOException {
        List<String> metadata = entries.keySet().stream()
                .filter(path -> path.equals("pack.mcmeta") || path.endsWith("/pack.mcmeta"))
                .sorted(Comparator.comparingInt(String::length).thenComparing(String::compareTo)).toList();
        if (metadata.isEmpty()) return new PackOverlays("", List.of(), false);
        String path = metadata.getFirst();
        ResourceIndex.Asset asset = entries.get(path);
        String text = asset.readUtf8();
        String location = asset.source().path() + "!/" + path;
        int index = -1;
        String field = "metadata";
        JsonElement offending = new JsonPrimitive(text);
        JsonArray overlays;
        try {
            JsonObject root = JsonParser.parseString(text).getAsJsonObject();
            if (!root.has("overlays")) return new PackOverlays("", List.of(), false);
            field = "overlays.entries";
            offending = root.get("overlays");
            overlays = root.getAsJsonObject("overlays").getAsJsonArray("entries");
            if (overlays == null || overlays.isEmpty()) return new PackOverlays("", List.of(), false);
        } catch (RuntimeException failure) {
            throw invalid(location, index, field, offending);
        }
        List<ResourceIndex.PackFormat> minima = new ArrayList<>();
        List<ResourceIndex.PackFormat> maxima = new ArrayList<>();
        List<String> names = new ArrayList<>();
        try {
            Set<String> directories = new HashSet<>();
            for (JsonElement value : overlays) {
                index++;
                field = "directory";
                offending = value;
                JsonObject entry = value.getAsJsonObject();
                offending = entry.get("directory");
                if (offending == null || !offending.isJsonPrimitive() || !offending.getAsJsonPrimitive().isString()) throw new IllegalArgumentException();
                String directory = entry.get("directory").getAsString();
                // Java permits version-like names and uppercase letters. Keep
                // path segments confined to the pack when accepting dots.
                if (!directory.matches("[a-zA-Z0-9_.-]+") || directory.equals(".") || directory.equals("..") || !directories.add(directory)) {
                    throw new IllegalArgumentException();
                }
                ResourceIndex.PackFormat min, max;
                if (entry.has("min_format") || entry.has("max_format")) {
                    if (!entry.has("min_format")) throw new MetadataException("Invalid pack overlay metadata: " + location + " overlays.entries[" + index + "]: missing min_format");
                    if (!entry.has("max_format")) throw new MetadataException("Invalid pack overlay metadata: " + location + " overlays.entries[" + index + "]: missing max_format");
                    field = "min_format"; offending = entry.get(field);
                    min = parse(entry.get("min_format"), false);
                    field = "max_format"; offending = entry.get(field);
                    max = parse(entry.get("max_format"), true);
                } else {
                    JsonElement range = entry.get("formats");
                    field = "formats"; offending = range;
                    if (range == null) throw new IllegalArgumentException();
                    if (range.isJsonObject()) {
                        field = "formats.min_inclusive"; offending = range.getAsJsonObject().get("min_inclusive");
                        min = parse(range.getAsJsonObject().get("min_inclusive"), false);
                        field = "formats.max_inclusive"; offending = range.getAsJsonObject().get("max_inclusive");
                        max = parse(range.getAsJsonObject().get("max_inclusive"), true);
                    } else if (range.isJsonArray()) {
                        JsonArray pair = range.getAsJsonArray();
                        if (pair.size() != 2) throw new IllegalArgumentException();
                        field = "formats[0]"; offending = pair.get(0);
                        min = parse(pair.get(0), false);
                        field = "formats[1]"; offending = pair.get(1);
                        max = parse(pair.get(1), true);
                    } else {
                        min = parse(range, false);
                        max = parse(range, true);
                    }
                }
                if (min.compareTo(max) > 0) throw new IllegalArgumentException();
                names.add(directory);
                minima.add(min);
                maxima.add(max);
            }
        } catch (RuntimeException failure) {
            throw invalid(location, index, field, offending);
        }
            ResourceIndex.PackFormat selected = format.get(kind);
            List<String> active = new ArrayList<>();
            for (int i = 0; i < names.size(); i++) {
                if (selected.compareTo(minima.get(i)) >= 0 && selected.compareTo(maxima.get(i)) <= 0) active.add(names.get(i));
            }
            return new PackOverlays(path.substring(0, path.length() - "pack.mcmeta".length()), List.copyOf(active), true);
    }

    private static MetadataException invalid(String location, int index, String field, JsonElement value) {
        String rendered = value == null ? "missing" : value.toString();
        if (rendered.length() > 80) rendered = rendered.substring(0, 80) + "...";
        return new MetadataException("Invalid pack overlay metadata: " + location
                + (index < 0 ? "" : " overlays.entries[" + index + "]") + ": " + field + " " + rendered);
    }

    private static ResourceIndex.PackFormat parse(JsonElement value, boolean upper) {
        if (value == null) throw new IllegalArgumentException();
        if (value.isJsonArray()) {
            JsonArray pair = value.getAsJsonArray();
            if (pair.size() < 1 || pair.size() > 2) throw new IllegalArgumentException();
            return new ResourceIndex.PackFormat(integer(pair.get(0)), pair.size() == 1 ? (upper ? Integer.MAX_VALUE : 0) : integer(pair.get(1)));
        }
        return new ResourceIndex.PackFormat(integer(value), upper ? Integer.MAX_VALUE : 0);
    }

    private static int integer(JsonElement value) {
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) throw new IllegalArgumentException();
        java.math.BigDecimal number = value.getAsBigDecimal();
        if (number.stripTrailingZeros().scale() > 0 || number.signum() < 0 || number.compareTo(java.math.BigDecimal.valueOf(Integer.MAX_VALUE)) > 0)
            throw new IllegalArgumentException();
        return number.intValueExact();
    }

    int order(String original) {
        if (!declared) return 0;
        if (!original.startsWith(prefix)) return -1;
        String path = original.substring(prefix.length());
        if (path.startsWith("assets/") || path.startsWith("data/")) return 0;
        for (int i = active.size() - 1; i >= 0; i--) if (path.startsWith(active.get(i) + "/")) return i + 1;
        return -1;
    }
}
