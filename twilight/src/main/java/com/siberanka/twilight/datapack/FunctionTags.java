/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Resolves function tag definitions. */
public final class FunctionTags {
    private FunctionTags() {
    }

    /** Immutable resolved tags and diagnostics. */
    public record Result(Map<String, List<String>> tags, List<String> problems) {
        public Result {
            Map<String, List<String>> copy = new TreeMap<>();
            tags.forEach((key, value) -> copy.put(key, List.copyOf(value)));
            tags = Collections.unmodifiableMap(copy);
            problems = List.copyOf(problems);
        }
    }

    private record Entry(String id, boolean tag, boolean required) {
    }

    /** Resolves the supplied tag files against existing function ids. */
    public static Result resolve(Map<String, String> tagFiles, Set<String> functions) {
        Map<String, List<Entry>> definitions = new TreeMap<>();
        List<String> problems = new ArrayList<>();
        int count = 0;
        int total = 0;
        for (Map.Entry<String, String> file : new TreeMap<>(tagFiles).entrySet()) {
            if (++count > 4096) {
                problems.add("tag limit");
                break;
            }
            try {
                JsonElement root = JsonParser.parseString(file.getValue());
                if (!root.isJsonObject()) {
                    throw new IllegalArgumentException();
                }
                JsonObject object = root.getAsJsonObject();
                if (!object.has("values") || !object.get("values").isJsonArray()) {
                    throw new IllegalArgumentException();
                }
                if (object.has("replace") && (!object.get("replace").isJsonPrimitive() || !object.get("replace").getAsJsonPrimitive().isBoolean())) {
                    throw new IllegalArgumentException();
                }
                int size = object.getAsJsonArray("values").size();
                if (size > 65536 - total) {
                    problems.add("tag limit");
                    break;
                }
                total += size;
                List<Entry> entries = new ArrayList<>();
                for (JsonElement value : object.getAsJsonArray("values")) {
                    JsonElement id = value;
                    boolean required = true;
                    if (value.isJsonObject()) {
                        JsonObject item = value.getAsJsonObject();
                        id = item.get("id");
                        if (item.has("required")) {
                            JsonElement flag = item.get("required");
                            if (!flag.isJsonPrimitive() || !flag.getAsJsonPrimitive().isBoolean()) {
                                throw new IllegalArgumentException();
                            }
                            required = flag.getAsBoolean();
                        }
                    }
                    if (id == null || !id.isJsonPrimitive() || !id.getAsJsonPrimitive().isString()) {
                        throw new IllegalArgumentException();
                    }
                    String name = id.getAsString();
                    boolean tag = name.startsWith("#");
                    if (tag) {
                        name = name.substring(1);
                    }
                    if (!name.contains(":")) {
                        name = "minecraft:" + name;
                    }
                    if (!name.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) {
                        throw new IllegalArgumentException();
                    }
                    entries.add(new Entry(name, tag, required));
                }
                definitions.put(file.getKey(), entries);
            } catch (RuntimeException exception) {
                problems.add(file.getKey() + ": invalid");
            }
        }
        Map<String, List<String>> resolved = new TreeMap<>();
        Set<String> failed = new HashSet<>();
        Set<String> visiting = new HashSet<>();
        List<String> stack = new ArrayList<>();
        for (String tag : definitions.keySet()) {
            expand(tag, definitions, functions, resolved, failed, visiting, stack, problems);
        }
        return new Result(resolved, problems);
    }

    private static List<String> expand(String tag, Map<String, List<Entry>> definitions, Set<String> functions,
            Map<String, List<String>> resolved, Set<String> failed, Set<String> visiting,
            List<String> stack, List<String> problems) {
        if (resolved.containsKey(tag)) {
            return resolved.get(tag);
        }
        if (failed.contains(tag) || !definitions.containsKey(tag)) {
            return null;
        }
        if (visiting.contains(tag)) {
            for (int index = stack.indexOf(tag); index < stack.size(); index++) {
                String cycleTag = stack.get(index);
                if (failed.add(cycleTag)) {
                    problems.add(cycleTag + ": cycle");
                }
            }
            return null;
        }
        visiting.add(tag);
        stack.add(tag);
        Set<String> values = new LinkedHashSet<>();
        for (Entry entry : definitions.get(tag)) {
            List<String> found = entry.tag() ? expand(entry.id(), definitions, functions, resolved, failed, visiting, stack, problems)
                    : functions.contains(entry.id()) ? List.of(entry.id()) : null;
            if (failed.contains(tag)) {
                break;
            }
            if (found == null && entry.required()) {
                failed.add(tag);
                problems.add(tag + ": missing " + (entry.tag() ? "#" : "") + entry.id());
                break;
            }
            if (found != null) {
                values.addAll(found);
            }
        }
        stack.remove(stack.size() - 1);
        visiting.remove(tag);
        if (failed.contains(tag)) {
            return null;
        }
        List<String> result = List.copyOf(values);
        resolved.put(tag, result);
        return result;
    }
}
