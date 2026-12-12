/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.source;

import com.google.gson.*;
import java.io.IOException;
import java.util.*;
import java.util.regex.Pattern;

/** Walks loot tables and records the component outcomes of item entries. */
public final class DatapackLootEvaluator {
    /** Component keys considered by the evaluator, in their defined order. */
    public static final List<String> TRACKED = List.of("minecraft:item_model", "minecraft:equippable",
            "minecraft:food", "minecraft:consumable", "minecraft:use_effects",
            "minecraft:enchantment_glint_override", "minecraft:max_stack_size");
    private static final String MODEL = "minecraft:item_model";
    private static final Pattern ID = Pattern.compile("(?:[a-z0-9_.-]+:)?[a-z0-9_./-]+");
    private static final Set<String> IGNORED = Set.of("set_count", "set_damage", "set_name", "set_lore",
            "enchant_randomly", "enchant_with_levels", "set_enchantments", "enchanted_count_increase",
            "furnace_smelt", "explosion_decay", "copy_name", "copy_custom_data", "set_custom_data",
            "set_attributes", "set_stew_effect", "set_potion", "set_instrument", "set_banner_pattern",
            "set_fireworks", "set_firework_explosion", "set_book_cover", "set_written_book_pages",
            "set_writable_book_pages", "set_ominous_bottle_amplifier", "set_custom_model_data",
            "toggle_tooltips", "set_contents", "modify_contents", "set_loot_table", "exploration_map",
            "fill_player_head", "limit_count", "apply_bonus", "copy_state", "discard", "set_random_dyes",
            "set_random_potion");

    /** The kind of component decision. */
    public enum Kind { REMOVE, VALUE, AMBIGUOUS }

    /** A component decision with an isolated JSON value. */
    public record Decision(Kind kind, JsonElement value) {
        public Decision {
            Objects.requireNonNull(kind);
            if ((kind == Kind.VALUE) != (value != null)) throw new IllegalArgumentException("Invalid decision value");
            if (value != null) value = value.deepCopy();
        }

        @Override
        public JsonElement value() { return value == null ? null : value.deepCopy(); }
    }

    /** One possible outcome of an item entry. */
    public record Observation(String base, String model, Map<String, Decision> components, String origin) {
        public Observation {
            components = Collections.unmodifiableMap(new TreeMap<>(components));
        }
    }

    /** Supplies parsed named resources. */
    public interface Loader {
        /** Loads a named loot table. */
        Optional<JsonElement> lootTable(String id) throws IOException;
        /** Loads a named item modifier. */
        Optional<JsonElement> itemModifier(String id) throws IOException;
    }

    /** A distinct issue encountered while walking resources. */
    public record Notice(String category, String origin) {}

    private final Loader loader;
    private final Map<String, Optional<JsonElement>> tables = new LinkedHashMap<>();
    private final Map<String, Optional<JsonElement>> modifiers = new LinkedHashMap<>();
    private final Set<Notice> notices = new LinkedHashSet<>();
    private final Set<String> activeTables = new LinkedHashSet<>();
    private final Set<String> activeModifiers = new LinkedHashSet<>();
    private final List<Observation> observations = new ArrayList<>();
    private int expansions;
    private int nodes;
    private int steps;
    private boolean stopped;

    /** Creates an evaluator using the supplied resource loader. */
    public DatapackLootEvaluator(Loader loader) { this.loader = Objects.requireNonNull(loader); }

    /**
     * Evaluates a table and returns its item alternatives in deterministic order. Caches, work budgets and notices are
     * shared by every call on this evaluator, so one collection run has one budget.
     */
    public List<Observation> evaluate(JsonElement table, String origin) {
        activeTables.clear();
        activeModifiers.clear();
        observations.clear();
        walkTable(table, origin, List.of(), 0);
        observations.sort(Comparator.comparing(Observation::origin).thenComparing(Observation::base)
                .thenComparing(Observation::model, Comparator.nullsFirst(Comparator.naturalOrder()))
                .thenComparing(observation -> observation.components().toString()));
        return List.copyOf(observations);
    }

    /** Returns distinct notices of all calls so far in first-seen order. */
    public List<Notice> notices() { return List.copyOf(notices); }

    private void notice(String category, String origin) { notices.add(new Notice(category, origin)); }

    private boolean visit(String origin, int depth) {
        if (stopped) return false;
        if (depth > 64) {
            notice("depth", origin);
            return false;
        }
        if (++nodes > 1_048_576) {
            notice("work", origin);
            stopped = true;
            return false;
        }
        return true;
    }

    private void walkTable(JsonElement element, String origin, List<JsonElement> suffix, int depth) {
        if (!visit(origin, depth)) return;
        if (++expansions > 16_384) {
            notice("work", origin);
            stopped = true;
            return;
        }
        if (element == null || !element.isJsonObject()) {
            notice("invalid", origin);
            return;
        }
        JsonObject table = element.getAsJsonObject();
        JsonElement pools = table.get("pools");
        if (pools == null || !pools.isJsonArray()) return;
        List<JsonElement> tableOps = join(functions(table), suffix);
        int i = 0;
        for (JsonElement poolElement : pools.getAsJsonArray()) {
            String poolOrigin = origin + " pools[" + i++ + "]";
            if (!visit(poolOrigin, depth + 1)) break;
            if (!poolElement.isJsonObject()) continue;
            JsonObject pool = poolElement.getAsJsonObject();
            JsonElement entries = pool.get("entries");
            if (entries == null || !entries.isJsonArray()) continue;
            List<JsonElement> poolOps = join(functions(pool), tableOps);
            int j = 0;
            for (JsonElement entry : entries.getAsJsonArray()) {
                walkEntry(entry, poolOrigin + ".entries[" + j++ + "]", poolOps, depth + 2);
                if (stopped) break;
            }
            if (stopped) break;
        }
    }

    private void walkEntry(JsonElement element, String origin, List<JsonElement> suffix, int depth) {
        if (!visit(origin, depth) || element == null || !element.isJsonObject()) return;
        JsonObject entry = element.getAsJsonObject();
        String type = qualify(string(entry, "type"));
        List<JsonElement> ops = join(functions(entry), suffix);
        if ("minecraft:item".equals(type)) {
            String base = qualify(string(entry, "name"));
            if (base == null) {
                notice("invalid", origin);
                return;
            }
            List<Branch> branches = new ArrayList<>();
            branches.add(new Branch(new TreeMap<>(), 0, false));
            branches = applyList(ops, branches, origin, depth + 1);
            for (Branch branch : branches) {
                Map<String, Decision> components = new TreeMap<>(branch.decisions());
                Decision modelDecision = components.remove(MODEL);
                String model = null;
                if (modelDecision != null && modelDecision.kind() == Kind.VALUE) {
                    JsonElement value = modelDecision.value();
                    if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) model = qualify(value.getAsString());
                }
                observations.add(new Observation(base, model, components, origin));
            }
        } else if ("minecraft:loot_table".equals(type)) {
            JsonElement value = entry.get("value");
            if (value == null) value = entry.get("name");
            if (value != null && value.isJsonObject()) {
                walkTable(value, origin + " > inline", ops, depth + 1);
            } else {
                String id = value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
                        ? qualify(value.getAsString()) : null;
                if (id == null) {
                    notice("invalid", origin);
                } else if (!activeTables.add(id)) {
                    notice("cycle", id);
                } else {
                    try {
                        Optional<JsonElement> loaded = load(id, true);
                        if (loaded != null && loaded.isPresent()) walkTable(loaded.get(), origin + " > " + id, ops, depth + 1);
                    } finally {
                        activeTables.remove(id);
                    }
                }
            }
        } else if (type != null && Set.of("minecraft:alternatives", "minecraft:group", "minecraft:sequence").contains(type)) {
            JsonElement children = entry.get("children");
            if (children != null && children.isJsonArray()) {
                int i = 0;
                for (JsonElement child : children.getAsJsonArray()) {
                    walkEntry(child, origin + ".children[" + i++ + "]", ops, depth + 1);
                    if (stopped) break;
                }
            }
        }
    }

    private Optional<JsonElement> load(String id, boolean table) {
        Map<String, Optional<JsonElement>> cache = table ? tables : modifiers;
        if (cache.containsKey(id)) return cache.get(id);
        if (tables.size() + modifiers.size() >= 8192) {
            notice("work", id);
            return null;
        }
        try {
            Optional<JsonElement> result = table ? loader.lootTable(id) : loader.itemModifier(id);
            if (result == null) {
                notice("invalid", id);
                return null;
            }
            cache.put(id, result);
            if (result.isEmpty()) notice("missing", id);
            return result;
        } catch (IOException | RuntimeException exception) {
            notice("invalid", id);
            return null;
        }
    }

    private record Branch(Map<String, Decision> decisions, int count, boolean limited) {}

    private List<Branch> applyList(List<JsonElement> functions, List<Branch> branches, String origin, int depth) {
        for (JsonElement function : functions) {
            branches = apply(function, branches, origin, depth);
            if (stopped || branches.isEmpty()) break;
        }
        return branches;
    }

    private List<Branch> apply(JsonElement element, List<Branch> branches, String origin, int depth) {
        if (!visit(origin, depth)) return branches;
        if (++steps > 262_144) {
            notice("work", origin);
            stopped = true;
            return branches;
        }
        if (element != null && element.isJsonArray()) {
            List<JsonElement> nested = new ArrayList<>();
            element.getAsJsonArray().forEach(nested::add);
            return applyList(nested, branches, origin, depth + 1);
        }
        List<Branch> ready = new ArrayList<>();
        List<Branch> limited = new ArrayList<>();
        for (Branch branch : branches) {
            if (branch.limited() || branch.count() >= 256) {
                if (!branch.limited()) notice("work", origin);
                limited.add(new Branch(ambiguous(branch.decisions()), branch.count(), true));
            } else {
                ready.add(new Branch(new TreeMap<>(branch.decisions()), branch.count() + 1, false));
            }
        }
        if (ready.isEmpty()) return limited;
        boolean conditional = element != null && element.isJsonObject()
                && element.getAsJsonObject().has("conditions")
                && element.getAsJsonObject().get("conditions").isJsonArray()
                && !element.getAsJsonObject().getAsJsonArray("conditions").isEmpty();
        List<Branch> unchanged = conditional ? copyBranches(ready) : List.of();
        List<Branch> applied = applyOne(element, ready, origin, depth);
        List<Branch> result = new ArrayList<>(limited);
        result.addAll(unchanged);
        result.addAll(applied);
        result = deduplicate(result);
        if (result.size() > 64) {
            notice("work", origin);
            Map<Decision, Branch> collapsed = new LinkedHashMap<>();
            for (Branch branch : result) {
                Decision model = branch.decisions().get(MODEL);
                Branch previous = collapsed.get(model);
                int count = previous == null ? branch.count() : Math.max(previous.count(), branch.count());
                boolean pathLimited = branch.limited() || previous != null && previous.limited();
                collapsed.put(model, new Branch(ambiguous(branch.decisions()), count, pathLimited));
            }
            result = new ArrayList<>(collapsed.values());
        }
        return result;
    }

    private List<Branch> applyOne(JsonElement element, List<Branch> branches, String origin, int depth) {
        if (element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isString())
            return reference(element.getAsString(), branches, origin, depth);
        if (element == null || !element.isJsonObject()) {
            notice("invalid", origin);
            return branches;
        }
        JsonObject function = element.getAsJsonObject();
        String kind = qualify(string(function, "function"));
        if (kind == null) kind = qualify(string(function, "type"));
        if ("minecraft:reference".equals(kind)) return reference(string(function, "name"), branches, origin, depth);
        if ("minecraft:sequence".equals(kind)) return applyList(functions(function), branches, origin, depth + 1);
        if ("minecraft:set_components".equals(kind)) {
            JsonElement components = function.get("components");
            if (components == null || !components.isJsonObject()) {
                notice("invalid", origin);
                return branches;
            }
            for (var entry : components.getAsJsonObject().entrySet()) {
                if (!visit(origin, depth + 1)) break;
                boolean remove = entry.getKey().startsWith("!");
                String key = qualify(remove ? entry.getKey().substring(1) : entry.getKey());
                if (key == null || !TRACKED.contains(key)) continue;
                Decision decision = remove ? new Decision(Kind.REMOVE, null) : new Decision(Kind.VALUE, entry.getValue());
                for (Branch branch : branches) branch.decisions().put(key, decision);
            }
            return branches;
        }
        if (kind != null && kind.startsWith("minecraft:") && IGNORED.contains(kind.substring(10))) return branches;
        notice("unsupported", kind == null ? origin : kind);
        if ("minecraft:set_item".equals(kind)) return List.of();
        List<Branch> result = new ArrayList<>();
        for (Branch branch : branches) result.add(new Branch(ambiguous(branch.decisions()), branch.count(), branch.limited()));
        return result;
    }

    private List<Branch> reference(String name, List<Branch> branches, String origin, int depth) {
        String id = qualify(name);
        if (id == null) {
            notice("invalid", origin);
            return branches;
        }
        if (!activeModifiers.add(id)) {
            notice("cycle", id);
            return branches;
        }
        try {
            Optional<JsonElement> loaded = load(id, false);
            if (loaded == null || loaded.isEmpty()) return branches;
            return apply(loaded.get(), branches, origin, depth + 1);
        } finally {
            activeModifiers.remove(id);
        }
    }

    private static Map<String, Decision> ambiguous(Map<String, Decision> source) {
        Map<String, Decision> result = new TreeMap<>(source);
        for (String key : TRACKED) if (!MODEL.equals(key)) result.put(key, new Decision(Kind.AMBIGUOUS, null));
        return result;
    }

    private static List<Branch> copyBranches(List<Branch> branches) {
        List<Branch> copy = new ArrayList<>();
        for (Branch branch : branches) copy.add(new Branch(new TreeMap<>(branch.decisions()), branch.count(), branch.limited()));
        return copy;
    }

    private static List<Branch> deduplicate(List<Branch> branches) {
        Map<Map<String, Decision>, Branch> unique = new LinkedHashMap<>();
        for (Branch branch : branches) {
            Branch previous = unique.get(branch.decisions());
            if (previous == null || branch.count() > previous.count() || branch.limited() && !previous.limited())
                unique.put(branch.decisions(), branch);
        }
        return new ArrayList<>(unique.values());
    }

    private static List<JsonElement> functions(JsonObject object) {
        List<JsonElement> result = new ArrayList<>();
        for (String key : List.of("functions", "modifier", "modifiers")) {
            JsonElement value = object.get(key);
            if (value == null) continue;
            if (value.isJsonArray()) value.getAsJsonArray().forEach(result::add);
            else result.add(value);
        }
        return result;
    }

    private static List<JsonElement> join(List<JsonElement> first, List<JsonElement> second) {
        List<JsonElement> result = new ArrayList<>(first);
        result.addAll(second);
        return result;
    }

    private static String string(JsonObject object, String key) {
        JsonElement value = object.get(key);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString() ? value.getAsString() : null;
    }

    private static String qualify(String value) {
        if (value == null || value.length() > 256 || !ID.matcher(value).matches() || value.contains("..")) return null;
        return value.contains(":") ? value : "minecraft:" + value;
    }
}
