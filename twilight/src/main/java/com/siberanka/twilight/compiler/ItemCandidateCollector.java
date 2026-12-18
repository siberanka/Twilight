package com.siberanka.twilight.compiler;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.siberanka.twilight.source.CustomItemDescriptor;
import com.siberanka.twilight.source.ResourceIndex;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Comparator;

final class ItemCandidateCollector {
    private final ResourceIndex resources;
    private final boolean expandedWeapons;
    private final boolean dynamicComposites;
    private final List<String> problems = new ArrayList<>();
    private final List<String> notices = new ArrayList<>();
    private com.siberanka.twilight.conflicts.Conflicts.CraftEngineYield craftEngineYield = com.siberanka.twilight.conflicts.Conflicts.CraftEngineYield.NONE;
    private int yieldedItems;

    ItemCandidateCollector withCraftEngineYield(com.siberanka.twilight.conflicts.Conflicts.CraftEngineYield value) {
        craftEngineYield = value;
        return this;
    }

    int yieldedItems() { return yieldedItems; }

    List<String> problems() { return List.copyOf(problems); }
    List<String> notices() { return List.copyOf(notices); }

    ItemCandidateCollector(ResourceIndex resources) {
        this(resources, false);
    }

    ItemCandidateCollector(ResourceIndex resources, boolean expandedWeapons) {
        this(resources, expandedWeapons, false);
    }

    ItemCandidateCollector(ResourceIndex resources, boolean expandedWeapons, boolean dynamicComposites) {
        this.resources = resources;
        this.expandedWeapons = expandedWeapons;
        this.dynamicComposites = dynamicComposites;
    }

    List<ItemCandidate> collect(List<CustomItemDescriptor> liveItems) throws IOException {
        Map<String, ItemCandidate> candidates = new LinkedHashMap<>();
        collectLegacy(candidates);
        JavaItemDefinitionResolver definitions = new JavaItemDefinitionResolver(resources, dynamicComposites);
        java.util.Set<String> failedItems = new java.util.HashSet<>();
        // Providers list their items in no fixed order (CraftEngine's registry differs between starts). The same
        // content must build the same pack and mappings, or every start would ask for another restart.
        List<CustomItemDescriptor> ordered = new java.util.ArrayList<>(liveItems);
        ordered.sort(java.util.Comparator.comparing(CustomItemDescriptor::baseItem)
                .thenComparing(item -> item.itemModel().orElse(""))
                .thenComparingInt(item -> item.customModelData().isPresent() ? item.customModelData().getAsInt() : Integer.MIN_VALUE)
                .thenComparing(CustomItemDescriptor::provider)
                .thenComparing(item -> item.displayName() == null ? "" : item.displayName()));
        for (CustomItemDescriptor item : ordered) {
            // The extension registers these Java item + model pairs itself. The same item also reaches Twilight
            // through recipe results and player inventories under another source name, so match the pair, not the
            // provider; only a yield without the extension's key list falls back to CraftEngine's own registry items.
            if (craftEngineYield.items() && (item.itemModel().isPresent() && craftEngineYield.itemKeys().contains(
                    item.baseItem() + "|" + JavaModelResolver.qualified(item.itemModel().get(), "minecraft"))
                    || craftEngineYield.itemKeys().isEmpty() && item.provider().equals("CraftEngine"))) {
                yieldedItems++;
                continue;
            }
            if (item.itemModel().isEmpty()) continue;
            String mappingModel = JavaModelResolver.qualified(item.itemModel().get(), "minecraft");
            try {
                for (JavaItemDefinitionResolver.Variant variant : definitions.resolve(mappingModel)) {
                    String key = item.baseItem() + '|' + mappingModel + '|' + variant.visualModels() + '|' + variant.predicates();
                    candidates.putIfAbsent(key, new ItemCandidate(item.baseItem(), mappingModel, variant.visualModels(),
                            OptionalInt.empty(), item.provider(), variant.predicates(), variant.priority(),
                            expandedWeapons ? definitions.weaponStates(mappingModel, item.baseItem(), variant) : List.of()));
                }
            } catch (IOException | RuntimeException failure) {
                if (failedItems.add(item.baseItem() + '|' + mappingModel))
                    problems.add(item.baseItem() + " -> " + mappingModel + ": " + message(failure));
            }
        }
        collectVanillaDefinitions(candidates, definitions);
        notices.addAll(definitions.notices());
        return List.copyOf(candidates.values());
    }

    /** Finds 1.21.4+ vanilla item definitions in place of model overrides, such as Magic's wands. */
    private void collectVanillaDefinitions(Map<String, ItemCandidate> candidates, JavaItemDefinitionResolver definitions) {
        String prefix = "assets/minecraft/items/";
        int unreadable = 0;
        for (String path : resources.pathsStartingWith(prefix)) {
            if (!path.endsWith(".json")) continue;
            String name = path.substring(prefix.length(), path.length() - ".json".length());
            if (name.contains("/")) continue;
            String baseItem = "minecraft:" + name;
            if (candidates.values().stream().anyMatch(candidate -> candidate.baseItem().equals(baseItem))) continue;
            String text = null;
            try {
                text = resources.find(path).orElseThrow().readUtf8();
                for (JavaItemDefinitionResolver.Variant variant : definitions.resolve(baseItem)) {
                    if (variant.visualModels().isEmpty()) continue;
                    boolean customModelData = false;
                    for (JsonElement element : variant.predicates()) {
                        if (!element.isJsonObject()) continue;
                        JsonObject predicate = element.getAsJsonObject();
                        if (!predicate.has("property") || !predicate.get("property").isJsonPrimitive()) continue;
                        String property = predicate.get("property").getAsString();
                        if (property.equals("custom_model_data") || property.equals("minecraft:custom_model_data")) {
                            customModelData = true;
                            break;
                        }
                    }
                    if (!customModelData) continue;
                    String key = baseItem + '|' + baseItem + '|' + variant.visualModels() + '|' + variant.predicates();
                    candidates.putIfAbsent(key, new ItemCandidate(baseItem, baseItem, variant.visualModels(),
                            OptionalInt.empty(), "pack-definition", variant.predicates(), variant.priority(),
                            expandedWeapons ? definitions.weaponStates(baseItem, baseItem, variant) : List.of()));
                }
            } catch (IOException | RuntimeException failure) {
                if (text != null && text.contains("custom_model_data")) unreadable++;
            }
        }
        if (unreadable > 0) notices.add(unreadable + " vanilla item definitions with custom model data could not be read");
    }

    private void collectLegacy(Map<String, ItemCandidate> candidates) throws IOException {
        String prefix = "assets/minecraft/models/item/";
        for (String path : resources.pathsStartingWith(prefix)) {
            try {
                JsonObject root = JsonParser.parseString(resources.find(path).orElseThrow().readUtf8()).getAsJsonObject();
                if (!root.has("overrides") || !root.get("overrides").isJsonArray()) continue;
                String itemPath = path.substring(prefix.length(), path.length() - ".json".length());
                String baseItem = "minecraft:" + itemPath;
                Map<Integer, List<LegacyOverride>> overrides = new LinkedHashMap<>();
                for (JsonElement element : root.getAsJsonArray("overrides")) {
                    try {
                        if (!element.isJsonObject()) continue;
                        JsonObject override = element.getAsJsonObject();
                        if (!override.has("model") || !override.has("predicate")) continue;
                        JsonObject predicate = override.getAsJsonObject("predicate");
                        if (!predicate.has("custom_model_data")) continue;
                        double raw = predicate.get("custom_model_data").getAsDouble();
                        if (!Double.isFinite(raw) || raw != Math.rint(raw) || raw < Integer.MIN_VALUE || raw > Integer.MAX_VALUE) continue;
                        int cmd = (int) raw;
                        String model = JavaModelResolver.qualified(override.get("model").getAsString(), "minecraft");
                        overrides.computeIfAbsent(cmd, ignored -> new ArrayList<>()).add(new LegacyOverride(model, predicate));
                    } catch (RuntimeException failure) {
                        problems.add("Skipped override in " + path + ": " + message(failure));
                    }
                }
                for (Map.Entry<Integer, List<LegacyOverride>> entry : overrides.entrySet()) {
                    int cmd = entry.getKey();
                    List<LegacyOverride> variants = entry.getValue();
                    LegacyOverride idle = variants.stream().filter(value -> value.predicate().size() == 1).findFirst().orElse(null);
                    if (idle == null) continue;
                    String key = baseItem + '|' + idle.model() + '|' + cmd;
                    List<String> nativeStates = nativeStateModels(baseItem, idle.model(), variants);
                    candidates.putIfAbsent(key, new ItemCandidate(baseItem, idle.model(), List.of(idle.model()), OptionalInt.of(cmd),
                            "legacy-pack", new JsonArray(), 0, nativeStates));
                    if (baseItem.equals("minecraft:crossbow")) {
                        for (LegacyOverride variant : variants) {
                            if (!isEnabled(variant.predicate(), "charged") && !isEnabled(variant.predicate(), "firework")) continue;
                            JsonObject charge = new JsonObject();
                            charge.addProperty("type", "match");
                            charge.addProperty("property", "charge_type");
                            charge.addProperty("value", isEnabled(variant.predicate(), "firework") ? "rocket" : "arrow");
                            JsonArray predicates = new JsonArray();
                            predicates.add(charge);
                            String chargedKey = baseItem + '|' + variant.model() + '|' + cmd + '|' + charge.get("value").getAsString();
                            candidates.putIfAbsent(chargedKey, new ItemCandidate(baseItem, variant.model(), List.of(variant.model()),
                                    OptionalInt.of(cmd), "legacy-pack", predicates, 2, List.of()));
                        }
                    }
                    if (baseItem.equals("minecraft:fishing_rod")) {
                        for (LegacyOverride variant : variants) {
                            if (!isEnabled(variant.predicate(), "cast")) continue;
                            JsonObject cast = new JsonObject();
                            cast.addProperty("type", "condition");
                            cast.addProperty("property", "fishing_rod_cast");
                            JsonArray predicates = new JsonArray();
                            predicates.add(cast);
                            String castKey = baseItem + '|' + variant.model() + '|' + cmd + "|cast";
                            candidates.putIfAbsent(castKey, new ItemCandidate(baseItem, variant.model(), List.of(variant.model()),
                                    OptionalInt.of(cmd), "legacy-pack", predicates, 1, List.of()));
                        }
                    }
                }
            } catch (IOException | RuntimeException failure) {
                problems.add("Skipped item model file " + path + ": " + message(failure));
            }
        }
    }

    private static String message(Exception failure) {
        return failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
    }

    private List<String> nativeStateModels(String baseItem, String idle, List<LegacyOverride> variants) {
        // Shields keep their static conversion because Bedrock draws its own blocking pose.
        if (expandedWeapons && baseItem.equals("minecraft:trident")) {
            return variants.stream().filter(value -> isEnabled(value.predicate(), "throwing"))
                    .map(LegacyOverride::model).findFirst()
                    .map(model -> List.of(idle, model, model, model)).orElse(List.of());
        }
        if (baseItem.equals("minecraft:bow")) {
            List<String> states = new ArrayList<>();
            states.add(idle);
            variants.stream().filter(value -> isEnabled(value.predicate(), "pulling"))
                    .sorted(Comparator.comparingDouble(value -> number(value.predicate(), "pull")))
                    .map(LegacyOverride::model).limit(3).forEach(states::add);
            return List.copyOf(states);
        }
        if (baseItem.equals("minecraft:crossbow")) {
            List<String> states = new ArrayList<>();
            states.add(idle);
            variants.stream().filter(value -> isEnabled(value.predicate(), "pulling"))
                    .sorted(Comparator.comparingDouble(value -> number(value.predicate(), "pull")))
                    .map(LegacyOverride::model).limit(3).forEach(states::add);
            if (expandedWeapons) {
                if (states.size() == 1) return List.of();
                while (states.size() < 4) states.add(states.getLast());
            }
            variants.stream().filter(value -> isEnabled(value.predicate(), "charged") && !isEnabled(value.predicate(), "firework"))
                    .map(LegacyOverride::model).findFirst().ifPresent(states::add);
            variants.stream().filter(value -> isEnabled(value.predicate(), "firework"))
                    .map(LegacyOverride::model).findFirst().ifPresent(states::add);
            return List.copyOf(states);
        }
        return List.of();
    }

    private static boolean isEnabled(JsonObject predicate, String key) {
        if (!predicate.has(key) || !predicate.get(key).isJsonPrimitive()) return false;
        var value = predicate.getAsJsonPrimitive(key);
        return value.isBoolean() ? value.getAsBoolean() : value.getAsDouble() > 0;
    }

    private static double number(JsonObject predicate, String key) {
        return predicate.has(key) ? predicate.get(key).getAsDouble() : 0;
    }

    private record LegacyOverride(String model, JsonObject predicate) { }
}
