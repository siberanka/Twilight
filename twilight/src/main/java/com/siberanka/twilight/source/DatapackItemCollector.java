/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE.
 * Datapack discovery additions for the Twilight fork. */
package com.siberanka.twilight.source;

import com.google.gson.*;
import com.siberanka.twilight.datapack.DatapackScan;
import com.siberanka.twilight.integration.heads.HeadSources;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

/** Static discovery only: never runs a datapack function or grants an item. */
public final class DatapackItemCollector {
    private static final long MAX_FILE = 2L * 1024 * 1024;
    private static final long MAX_TOTAL = 64L * 1024 * 1024;
    private static final int MAX_ITEMS = 8192;
    private static final int MAX_FILES = 20_000;
    private static final int MAX_LINE = 32_768;
    private static final int MAX_MODIFIERS = 256;
    private static final int MAX_COMPONENT_STEPS = 262_144;
    private static final int MAX_JSON_NODES = 1_048_576;
    private static final int MAX_ID_LENGTH = 256;
    /** Keys whose value is a list of item functions applied to the stacks below them. */
    private static final List<String> MODIFIER_KEYS = List.of("functions", "modifier", "modifiers");
    private static final long MAX_REFERENCE_BYTES = 8L * 1024 * 1024;
    private static final Pattern ID = Pattern.compile("(?:[a-z0-9_.-]+:)?[a-z0-9_./-]+");
    // Literal serialized ItemStacks, with id and optional count before components.
    private static final Pattern STACK = Pattern.compile("\\{\\s*[\"']?id[\"']?\\s*:\\s*[\"']?((?:minecraft:)?[a-z0-9_]+)[\"']?\\s*,\\s*(?:[\"']?count[\"']?\\s*:\\s*\\d+[bBsS]?\\s*,\\s*)?[\"']?components[\"']?\\s*:\\s*\\{\\s*[\"']?(?:minecraft:)?item_model[\"']?\\s*:\\s*[\"']?([a-z0-9_.-]+:[a-z0-9_./-]+)[\"']?");
    private static final Pattern COMPONENT_ITEM = Pattern.compile("\\b((?:minecraft:)?[a-z0-9_]+)\\[\\s*(?:minecraft:)?item_model\\s*=\\s*[\"']?([a-z0-9_.-]+:[a-z0-9_./-]+)[\"']?");
    // A literal display item carrier with a macro model argument. Bind only in the same namespace
    // to structured block definitions; never assign every model to every vanilla item.
    private static final Pattern DISPLAY_MACRO = Pattern.compile("\\{\\s*[\"']?id[\"']?\\s*:\\s*[\"']?((?:minecraft:)?[a-z0-9_]+)[\"']?\\s*,\\s*(?:[\"']?count[\"']?\\s*:\\s*\\d+[bBsS]?\\s*,\\s*)?[\"']?components[\"']?\\s*:\\s*\\{\\s*[\"']?(?:minecraft:)?item_model[\"']?\\s*:\\s*[\"']?\\$\\(model\\)");
    private record BlockModel(String path, String model, String parentKey) {}
    private record MacroCarrier(String namespace, String function, String carrier) {}
    private record Linker(String file, Set<String> callees, String text) {}
    private final Map<String, Set<MacroCarrier>> displayCarriers = new TreeMap<>();
    private final List<Linker> linkers = new ArrayList<>();
    private int carrierCount;
    private long linkerBytes;
    private final Set<BlockModel> blockModels = new LinkedHashSet<>();
    private final Set<String> entityHeads = new TreeSet<>();
    private static final Pattern MODEL_REFERENCE=Pattern.compile("[\"']?(?:minecraft:)?(?:item_model|model)[\"']?\\s*[:=]\\s*[\"']?([a-z0-9_.-]+:[a-z0-9_./-]+)");
    private final Set<String> referencedModels=new TreeSet<>();
    private final MacroDisplayDiscovery macroDisplays=new MacroDisplayDiscovery();
    private final ResourceIndex resources;
    private final Map<String, CustomItemDescriptor> items = new TreeMap<>();
    private final Map<String, List<Map<String, DatapackLootEvaluator.Decision>>> lootObservations = new TreeMap<>();
    private final Set<String> lootKeys = new TreeSet<>(), otherKeys = new TreeSet<>(), overflowKeys = new TreeSet<>();
    private final Set<String> overflowDecisionKeys = new TreeSet<>();
    private final Set<String> displayModels = new TreeSet<>(), heads = new TreeSet<>(), displayHeads = new TreeSet<>();
    private final List<String> notices = new ArrayList<>();
    private final Map<String, TreeSet<String>> noticeExamples = new TreeMap<>();
    private final Map<String, Integer> noticeCounts = new TreeMap<>();
    private final Set<String> noticeSeen = new HashSet<>();
    private final Map<String, Optional<JsonElement>> modifierCache = new HashMap<>();
    private int componentSteps;
    /** Depth of the stack a trade gives while its given_item_modifier is visited; -1 otherwise. */
    private int givenModifierDepth = -1;
    private int jsonNodes;
    private long referenceBytes;

    public record Result(List<CustomItemDescriptor> items, Set<String> displayModels,
                         Set<String> heads, Set<String> displayHeads, Set<String> entityHeads, int macroBlockMappings,
                         int macroDisplayMappings, Set<String> referencedModels, List<String> notices,
                         Map<String, Map<String, DatapackLootEvaluator.Decision>> components) {
        public Result {
            Map<String, Map<String, DatapackLootEvaluator.Decision>> copy = new TreeMap<>();
            components.forEach((key, value) -> {
                if (!value.isEmpty()) copy.put(key, Collections.unmodifiableMap(new TreeMap<>(value)));
            });
            components = Collections.unmodifiableMap(copy);
        }
        public static final Result EMPTY = new Result(List.of(), Set.of(), Set.of(), Set.of(), Set.of(),
                0, 0, Set.of(), List.of(), Map.of());
    }

    private DatapackItemCollector(ResourceIndex resources) { this.resources = resources; }

    public static Result collect(ResourceIndex resources) throws IOException {
        return collect(resources, false, 0);
    }

    /** Collects datapack items, optionally using the complete static scanner. */
    public static Result collect(ResourceIndex resources, boolean staticAnalysis, int dataPackFormat) throws IOException {
        return new DatapackItemCollector(resources).collect(staticAnalysis, dataPackFormat);
    }

    private Result collect(boolean staticAnalysis, int dataPackFormat) throws IOException {
        DatapackLootEvaluator evaluator = new DatapackLootEvaluator(new DatapackLootEvaluator.Loader() {
            public Optional<JsonElement> lootTable(String id) throws IOException {
                return readLootResource(id, List.of("loot_table", "loot_tables"));
            }
            public Optional<JsonElement> itemModifier(String id) throws IOException {
                return readLootResource(id, List.of("item_modifier", "item_modifiers"));
            }
        });
        long total = 0;
        int files = 0;
        for (String path : resources.pathsStartingWith("data/")) {
            if (path.length() > MAX_ID_LENGTH + 32) continue;
            String[] parts = path.split("/", 4);
            if (parts.length != 4 || !parts[1].matches("[a-z0-9_.-]+")) continue;
            if (Arrays.stream(path.split("/")).anyMatch(part -> part.startsWith("._") || part.equals("__MACOSX"))) continue;
            boolean function = path.endsWith(".mcfunction") && Set.of("function", "functions").contains(parts[2]);
            // villager_trade (26.x): the stacks a villager or wandering trader gives and wants, with given_item_modifier.
            boolean json = path.endsWith(".json") && Set.of("loot_table", "loot_tables", "recipe", "recipes",
                    "item_modifier", "item_modifiers", "villager_trade").contains(parts[2]);
            if (!function && !json) continue;
            if (++files > MAX_FILES) {
                note("datapack discovery: file limit reached");
                break;
            }
            var asset = resources.find(path).orElseThrow();
            if (asset.size() > MAX_FILE || total + asset.size() > MAX_TOTAL) {
                note("datapack discovery: size limit skipped " + path);
                continue;
            }
            total += asset.size();
            String source = asset.readUtf8();
            if (function) {
                String functionId = parts[1] + ":" + parts[3].substring(0, parts[3].length() - ".mcfunction".length());
                Set<String> callees = new TreeSet<>();
                for (String line : source.split("\\R")) {
                    if (line.length() > MAX_LINE) {
                        note("datapack discovery: long function line skipped " + path);
                        continue;
                    }
                    if (line.stripLeading().startsWith("#")) continue;
                    String callee = DatapackScan.linkedFunction(line);
                    if (callee != null) callees.add(callee);
                    if (!staticAnalysis) macroDisplays.accept(path,line);
                    references(line);
                    if (line.contains("eyJ") || line.contains("ewo") || line.contains("e3") || line.contains("textures.minecraft.net")) {
                        Set<String> found = HeadSources.literalSkins(line);
                        addHeads(heads, found);
                        if (line.contains("item_display")) addHeads(displayHeads, found);
                        if (line.contains("summon ") || line.contains("armor_stand") || line.contains("item_display"))
                            addHeads(entityHeads, found);
                    }
                    if (!line.contains("item_model")) continue;
                    if (line.contains("summon ") && line.contains("item_display") && line.contains("$(model)")) {
                        var macro = DISPLAY_MACRO.matcher(line);
                        while (macro.find()) {
                            String base = qualify(macro.group(1));
                            if (base != null && base.startsWith("minecraft:") && carrierCount < MAX_ITEMS) {
                                Set<MacroCarrier> carriers = displayCarriers.computeIfAbsent(parts[1], ignored ->
                                        new TreeSet<>(Comparator.comparing(MacroCarrier::carrier).thenComparing(MacroCarrier::function)));
                                if (carriers.size() < 32 && carriers.add(new MacroCarrier(parts[1], functionId, base))) carrierCount++;
                            }
                        }
                    }
                    if (!staticAnalysis) for (Pattern pattern : List.of(STACK, COMPONENT_ITEM)) {
                        var matcher = pattern.matcher(line);
                        while (matcher.find()) {
                            String base = qualify(matcher.group(1)), model = qualify(matcher.group(2));
                            add(base, model, null, path, false);
                            if (line.contains("item_display") && items.containsKey(base + "|" + model))
                                displayModels.add("model=" + model);
                        }
                    }
                }
                if (!callees.isEmpty()) {
                    long bytes = source.getBytes(StandardCharsets.UTF_8).length;
                    if (bytes > MAX_REFERENCE_BYTES - linkerBytes) {
                        notice("work", functionId);
                    } else {
                        linkerBytes += bytes;
                        linkers.add(new Linker(functionId, Set.copyOf(callees), source));
                    }
                }
            } else {
                try {
                    JsonElement tree = JsonParser.parseString(source);
                    references(source);
                    addHeads(heads, HeadSources.literalSkins(source));
                    if (Set.of("loot_table", "loot_tables").contains(parts[2])) {
                        for (var observation : evaluator.evaluate(tree, path)) {
                            if (observation.model() == null) continue;
                            var decision = observation.components().get("minecraft:equippable");
                            JsonElement value = decision != null && decision.kind() == DatapackLootEvaluator.Kind.VALUE
                                    ? decision.value() : null;
                            JsonObject equipment = value != null && value.isJsonObject() ? value.getAsJsonObject() : null;
                            add(observation.base(), observation.model(), equipment, path, true);
                            String key = observation.base() + "|" + observation.model();
                            if (items.containsKey(key)) {
                                var observations = lootObservations.computeIfAbsent(key, ignored -> new ArrayList<>());
                                if (observations.size() < 64) observations.add(observation.components());
                                else {
                                    if (!observation.components().isEmpty()) overflowDecisionKeys.add(key);
                                    if (overflowKeys.add(key)) notice("work", key);
                                }
                            }
                        }
                    } else {
                        visit(tree, List.of(), path, 0);
                    }
                    findBlockModels(tree, path, null, 0);
                } catch (RuntimeException invalid) {
                    note("datapack discovery: could not parse " + path);
                }
            }
        }
        for (var issue : evaluator.notices()) notice(issue.category(), issue.origin());
        int macroMappings = 0;
        for (BlockModel block : blockModels) {
            for (MacroCarrier carrier : displayCarriers.getOrDefault(block.path().split("/")[1], Set.of())) {
                boolean linked = block.parentKey() != null && linkers.stream().anyMatch(linker ->
                        linker.file().startsWith(carrier.namespace() + ":") && linker.callees().contains(carrier.function())
                                && containsKey(linker.text(), block.parentKey()));
                if (!linked) {
                    notice("ambiguous", carrier.carrier() + "|" + block.model());
                    continue;
                }
                int before = items.size();
                add(carrier.carrier(), block.model(), null, block.path(), false);
                if (items.containsKey(carrier.carrier() + "|" + block.model())) displayModels.add("model=" + block.model());
                macroMappings += items.size() - before;
            }
        }
        int forwarded = 0;
        for (var mapping : staticAnalysis ? List.<MacroDisplayDiscovery.Mapping>of() : macroDisplays.finish()) {
            int before=items.size();
            add(mapping.base(),mapping.model(),null,mapping.source(), false);
            if(items.containsKey(mapping.base()+"|"+mapping.model()))displayModels.add("model="+mapping.model());
            forwarded+=items.size()-before;
        }
        if (!staticAnalysis && macroDisplays.limited()) note("datapack discovery: literal macro limit reached");
        if (staticAnalysis) {
            DatapackScan.Source source = new DatapackScan.Source() {
                public List<String> paths() { return resources.pathsStartingWith("data/"); }
                public long size(String path) { return resources.find(path).map(a -> a.size()).orElse(0L); }
                public byte[] read(String path) throws IOException {
                    return resources.find(path).orElseThrow(() -> new IOException("Missing " + path)).readBytes();
                }
            };
            var scan = DatapackScan.scan(source, dataPackFormat);
            for (var discovered : scan.items()) {
                var appearance = discovered.appearance();
                if (appearance.itemModel().isEmpty()) continue;
                String origin = discovered.origin();
                int start = origin.indexOf(' ') + 1;
                int end = origin.indexOf(':', start);
                if (start == 0 || end < start) continue;
                String base = appearance.baseItem();
                String model = appearance.itemModel().get();
                if (!discovered.proven()) {
                    if (referencedModels.size() < 32_768) referencedModels.add(model);
                    notice("ambiguous", origin);
                    continue;
                }
                add(base, model, null, "data/" + origin.substring(start, end) + "/", false);
                if (discovered.display() && items.containsKey(base + "|" + model)) {
                    displayModels.add("model=" + model);
                }
            }
            var counters = scan.counters();
            note("datapack static analysis: functions=" + counters.functions() + " commands=" + counters.commands()
                    + " structures=" + counters.structures() + " items=" + counters.items()
                    + " problems=" + scan.problems().size());
            for (String problem : scan.problems().stream().limit(20).toList()) {
                note("datapack static analysis: " + problem);
            }
        }
        Map<String, Map<String, DatapackLootEvaluator.Decision>> componentDecisions = new TreeMap<>();
        for (var entry : lootObservations.entrySet()) {
            String key = entry.getKey();
            var observations = entry.getValue();
            if (otherKeys.contains(key) || overflowKeys.contains(key)) {
                if (overflowDecisionKeys.contains(key)
                        || observations.stream().anyMatch(observation -> !observation.isEmpty()))
                    notice("ambiguous", key + " components");
                continue;
            }
            Map<String, DatapackLootEvaluator.Decision> decisions = new TreeMap<>();
            for (String component : DatapackLootEvaluator.TRACKED) {
                if (observations.stream().noneMatch(observation -> observation.containsKey(component))) continue;
                var decision = observations.get(0).get(component);
                if (decision != null && decision.kind() != DatapackLootEvaluator.Kind.AMBIGUOUS
                        && observations.stream().allMatch(observation -> decision.equals(observation.get(component)))) {
                    decisions.put(component, decision);
                } else {
                    notice("ambiguous", key + " " + component);
                }
            }
            if (!decisions.isEmpty()) componentDecisions.put(key, decisions);
        }
        for (var entry : noticeExamples.entrySet()) {
            notices.addAll(entry.getValue());
            int count = noticeCounts.get(entry.getKey());
            if (count > entry.getValue().size()) notices.add("datapack discovery: " + entry.getKey() + " total=" + count);
        }
        return new Result(List.copyOf(items.values()), Set.copyOf(displayModels), Set.copyOf(heads),
                Set.copyOf(displayHeads), Set.copyOf(entityHeads), macroMappings, forwarded,
                Set.copyOf(referencedModels), List.copyOf(notices), componentDecisions);
    }

    private static void addHeads(Set<String> target, Set<String> hashes) {
        if (target.size() == MAX_ITEMS) return;
        for (String hash : hashes) {
            target.add(hash);
            if (target.size() == MAX_ITEMS) return;
        }
    }

    private void references(String text) {
        if(!text.contains("model"))return;
        var matcher=MODEL_REFERENCE.matcher(text);
        while (referencedModels.size() < 32_768 && matcher.find()) {
            String model = qualify(matcher.group(1));
            if (model != null) referencedModels.add(model);
        }
    }

    private void findBlockModels(JsonElement element, String path, String parentKey, int depth) {
        if (depth > 64 || element == null || element.isJsonNull() || !visitJsonNode()) return;
        if (element.isJsonArray()) {
            for (JsonElement child : element.getAsJsonArray()) {
                findBlockModels(child, path, null, depth + 1);
                if (jsonNodes == MAX_JSON_NODES) break;
            }
        } else if (element.isJsonObject()) {
            JsonObject object = element.getAsJsonObject();
            String model = qualify(string(object, "model")), block = qualify(string(object, "block"));
            if (model != null && block != null && block.startsWith("minecraft:")
                    && qualify(string(object, "loot_table")) != null && blockModels.size() < MAX_ITEMS)
                blockModels.add(new BlockModel(path, model, parentKey));
            for (var entry : object.entrySet()) {
                findBlockModels(entry.getValue(), path, entry.getKey(), depth + 1);
                if (jsonNodes == MAX_JSON_NODES) break;
            }
        }
    }

    private void visit(JsonElement element, List<JsonObject> inherited, String path, int depth) throws IOException {
        if (depth > 64 || element == null || element.isJsonNull() || !visitJsonNode()) return;
        if (element.isJsonArray()) {
            for (JsonElement child : element.getAsJsonArray()) {
                visit(child, inherited, path, depth + 1);
                if (jsonNodes == MAX_JSON_NODES) break;
            }
            return;
        }
        if (!element.isJsonObject()) return;
        JsonObject object = element.getAsJsonObject();
        List<JsonObject> modifiers = new ArrayList<>();
        for (String key : MODIFIER_KEYS)
            components(object.get(key), modifiers, new HashSet<>(), depth + 1);
        // Entry modifiers run before pool/table modifiers.
        modifiers.addAll(inherited.subList(0, Math.min(inherited.size(), MAX_MODIFIERS - modifiers.size())));
        String base = null;
        if ("minecraft:item".equals(qualify(string(object, "type")))) base = string(object, "name");
        // A trade's given_item_modifier changes only the stack it gives, which may name no components itself.
        boolean givenStack = !inherited.isEmpty() && object.has("id") && depth > 0 && givenModifierDepth == depth;
        if (base == null && (object.has("components") || givenStack)) {
            base = string(object, "id");
            if (base == null) base = string(object, "item");
        }
        if (base != null) {
            List<JsonObject> all = new ArrayList<>();
            if (object.has("components") && object.get("components").isJsonObject())
                all.add(object.getAsJsonObject("components"));
            all.addAll(modifiers);
            // Keep conditional alternatives rather than assuming mutually exclusive loot conditions are true.
            JsonObject fallbackEquipment = null;
            for (JsonObject component : all) {
                fallbackEquipment = equipment(component);
                if (fallbackEquipment != null) break;
            }
            for (JsonObject component : all) {
                String model = component(component, "item_model");
                if (model == null) continue;
                JsonObject equipment = equipment(component);
                if (equipment == null) equipment = fallbackEquipment;
                add(qualify(base), qualify(model), equipment, path, false);
            }
        }
        for (var entry : object.entrySet()) {
            if (entry.getKey().equals("components") || MODIFIER_KEYS.contains(entry.getKey())
                    || entry.getKey().equals("given_item_modifier")) continue;
            if (entry.getKey().equals("gives") && object.has("given_item_modifier")) {
                List<JsonObject> given = new ArrayList<>();
                components(object.get("given_item_modifier"), given, new HashSet<>(), depth + 1);
                given.addAll(modifiers.subList(0, Math.min(modifiers.size(), MAX_MODIFIERS - given.size())));
                int previous = givenModifierDepth;
                givenModifierDepth = depth + 1;
                try {
                    visit(entry.getValue(), given, path, depth + 1);
                } finally {
                    givenModifierDepth = previous;
                }
            } else {
                visit(entry.getValue(), modifiers, path, depth + 1);
            }
            if (jsonNodes == MAX_JSON_NODES) break;
        }
    }

    private boolean visitJsonNode() {
        if (jsonNodes == MAX_JSON_NODES) return false;
        if (++jsonNodes == MAX_JSON_NODES) note("datapack discovery: JSON work limit reached");
        return true;
    }

    private void components(JsonElement element, List<JsonObject> out, Set<String> active, int depth) throws IOException {
        if (depth > 64 || element == null || element.isJsonNull() || out.size() >= MAX_MODIFIERS) return;
        if (componentSteps == MAX_COMPONENT_STEPS) {
            note("datapack discovery: modifier work limit reached");
            return;
        }
        componentSteps++;
        if (element.isJsonArray()) {
            for (JsonElement child : element.getAsJsonArray()) {
                components(child, out, active, depth + 1);
                if (out.size() >= MAX_MODIFIERS || componentSteps == MAX_COMPONENT_STEPS) break;
            }
        } else if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
            reference(element.getAsString(), out, active, depth);
        } else if (element.isJsonObject()) {
            JsonObject object = element.getAsJsonObject();
            String kind = qualify(string(object, "function"));
            if (kind == null) kind = qualify(string(object, "type"));
            if ("minecraft:set_components".equals(kind) && object.has("components") && object.get("components").isJsonObject())
                out.add(object.getAsJsonObject("components"));
            if ("minecraft:reference".equals(kind)) reference(string(object, "name"), out, active, depth);
            for (String key : List.of("functions", "modifier", "modifiers"))
                components(object.get(key), out, active, depth + 1);
        }
    }

    private void reference(String name, List<JsonObject> out, Set<String> active, int depth) throws IOException {
        String id = qualify(name);
        if (id == null || !active.add(id)) return;
        try {
            Optional<JsonElement> cached = modifierCache.get(id);
            if (cached == null) {
                if (modifierCache.size() >= MAX_ITEMS) {
                    note("datapack discovery: referenced modifier limit reached");
                    return;
                }
                cached = readModifier(id);
                modifierCache.put(id, cached);
            }
            if (cached.isPresent()) components(cached.get(), out, active, depth + 1);
        } finally { active.remove(id); }
    }

    private Optional<JsonElement> readModifier(String id) throws IOException {
        String[] parts = id.split(":", 2);
        for (String folder : List.of("item_modifier", "item_modifiers")) {
            var file = resources.find("data/" + parts[0] + "/" + folder + "/" + parts[1] + ".json");
            if (file.isEmpty() || file.get().size() > MAX_FILE) continue;
            if (file.get().size() > MAX_REFERENCE_BYTES - referenceBytes) {
                note("datapack discovery: referenced modifier byte limit reached");
                return Optional.empty();
            }
            referenceBytes += file.get().size();
            try {
                return Optional.of(JsonParser.parseString(file.get().readUtf8()));
            } catch (RuntimeException invalid) {
                note("datapack discovery: invalid item modifier " + id);
                return Optional.empty();
            }
        }
        return Optional.empty();
    }

    private Optional<JsonElement> readLootResource(String id, List<String> folders) throws IOException {
        String[] parts = id.split(":", 2);
        for (String folder : folders) {
            var file = resources.find("data/" + parts[0] + "/" + folder + "/" + parts[1] + ".json");
            if (file.isEmpty()) continue;
            if (file.get().size() > MAX_FILE || file.get().size() > MAX_REFERENCE_BYTES - referenceBytes)
                throw new IOException("Referenced resource size limit exceeded");
            referenceBytes += file.get().size();
            try {
                return Optional.of(JsonParser.parseString(file.get().readUtf8()));
            } catch (RuntimeException invalid) {
                throw new IOException("Invalid referenced resource", invalid);
            }
        }
        return Optional.empty();
    }

    private void add(String base, String model, JsonObject equipment, String path, boolean fromLoot) {
        // Java reads an id without a namespace as minecraft:id.
        model = qualify(model);
        if (base == null || model == null || !base.startsWith("minecraft:") || base.equals("minecraft:air")) return;
        String[] parts = model.split(":", 2);
        if (resources.find("assets/" + parts[0] + "/items/" + parts[1] + ".json").isEmpty()) return;
        Optional<CustomItemDescriptor.Equipment> worn = Optional.empty();
        if (equipment != null) {
            String slot = string(equipment, "slot");
            if (slot != null && CustomItemDescriptor.Equipment.SLOTS.contains(slot))
                worn = Optional.of(new CustomItemDescriptor.Equipment(slot,
                        Optional.ofNullable(qualify(string(equipment, "asset_id")))));
        }
        String key = base + "|" + model;
        if (!items.containsKey(key) && items.size() >= MAX_ITEMS) {
            note("datapack discovery: item limit reached");
            return;
        }
        var descriptor = new CustomItemDescriptor("datapack:" + path.split("/")[1], base, Optional.of(model),
                OptionalInt.empty(), model, worn);
        items.merge(key, descriptor, (a, b) -> a.equipment().isEmpty() && b.equipment().isPresent() ? b : a);
        (fromLoot ? lootKeys : otherKeys).add(key);
    }

    private void note(String message) { if (notices.size() < 100 && !notices.contains(message)) notices.add(message); }
    private void notice(String category, String origin) {
        String example = "datapack discovery: " + category + " " + origin.substring(0, Math.min(160, origin.length()));
        if (noticeSeen.size() < 65_536 && !noticeSeen.add(example)) return;
        noticeCounts.merge(category, 1, Integer::sum);
        TreeSet<String> examples = noticeExamples.computeIfAbsent(category, ignored -> new TreeSet<>());
        examples.add(example);
        if (examples.size() > 100) examples.pollLast();
    }
    private static boolean containsKey(String text, String key) {
        if (key.isEmpty()) return false;
        int index = -1;
        while ((index = text.indexOf(key, index + 1)) >= 0) {
            int end = index + key.length();
            if ((index == 0 || !keyCharacter(text.charAt(index - 1)))
                    && (end == text.length() || !keyCharacter(text.charAt(end)))) return true;
        }
        return false;
    }
    private static boolean keyCharacter(char c) {
        return c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '_' || c == ':' || c == '-';
    }
    private static JsonObject equipment(JsonObject components) {
        JsonElement e = components.has("minecraft:equippable") ? components.get("minecraft:equippable") : components.get("equippable");
        return e != null && e.isJsonObject() ? e.getAsJsonObject() : null;
    }
    private static String component(JsonObject object, String key) {
        return string(object, object.has("minecraft:" + key) ? "minecraft:" + key : key);
    }
    private static String string(JsonObject object, String key) {
        JsonElement e = object.get(key);
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isString() ? e.getAsString() : null;
    }
    private static String qualify(String value) {
        if (value == null || value.length() > MAX_ID_LENGTH || !ID.matcher(value).matches() || value.contains("..")) return null;
        return value.contains(":") ? value : "minecraft:" + value;
    }
}
