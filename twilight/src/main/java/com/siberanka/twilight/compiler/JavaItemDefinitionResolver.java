package com.siberanka.twilight.compiler;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.siberanka.twilight.source.ResourceIndex;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Expands Java 1.21.4+ item definition trees into Geyser-compatible visual variants.
 *
 * <p>Geyser's item mappings know only some of Java's properties, under their own names; a definition that names
 * another one is refused by Geyser as a whole (the item then shows as its base item). Properties Bedrock cannot
 * evaluate (using an item, the display context, pull progress, the time...) therefore become the state a player
 * sees most: the {@code on_false} branch of a condition, the fallback of a select or range (else its first case
 * or lowest entry).
 */
final class JavaItemDefinitionResolver {
    /** Geyser's condition, match and range properties (item mappings v2). */
    static final Set<String> CONDITIONS = Set.of("broken", "damaged", "custom_model_data", "has_component", "fishing_rod_cast");
    static final Set<String> MATCHES = Set.of("charge_type", "trim_material", "context_dimension", "custom_model_data");
    static final Set<String> RANGES = Set.of("bundle_fullness", "damage", "count", "custom_model_data");

    private static final int MAX_DEFINITION_BYTES = 2 * 1024 * 1024;
    private static final int MAX_VISITED_NODES = 4096;
    private final ResourceIndex resources;
    private final boolean dynamicComposites;
    private String lastIdentifier;
    private JsonObject lastNode;
    private final List<String> notices = new ArrayList<>();
    private final Set<String> noticedIdentifiers = new java.util.HashSet<>();
    private String resolvingIdentifier;

    List<String> notices() { return List.copyOf(notices); }

    JavaItemDefinitionResolver(ResourceIndex resources) {
        this(resources, false);
    }

    JavaItemDefinitionResolver(ResourceIndex resources, boolean dynamicComposites) {
        this.resources = resources;
        this.dynamicComposites = dynamicComposites;
    }

    List<Variant> resolve(String identifier) throws IOException {
        String qualified = JavaModelResolver.qualified(identifier, "minecraft");
        resolvingIdentifier = qualified;
        JsonObject model = definition(qualified);
        if (model == null) return List.of(new Variant(List.of(qualified), new JsonArray(), 0));
        List<Variant> variants = new ArrayList<>();
        visit(model, JavaModelResolver.namespace(qualified), new JsonArray(), 0, variants, 0);
        if (variants.isEmpty()) throw new IOException("Item definition has no renderable model: " + qualified);
        return List.copyOf(variants);
    }

    /**
     * A root display-context select is a client-side choice, not a Geyser item
     * predicate. Resolve its exact authored hand or GUI model independently.
     * More complex predicate trees retain their normal mapping.
     */
    List<String> contextModels(String identifier, String context) throws IOException {
        String qualified = JavaModelResolver.qualified(identifier, "minecraft");
        JsonObject node = definition(qualified);
        if (node == null) return List.of();
        if (!namespaced(node, "type", "").equals("minecraft:select") || !property(node).equals("display_context"))
            return List.of();
        JsonObject chosen = contextBranch(node, context);
        if (chosen == null) return List.of();
        List<Variant> variants = new ArrayList<>();
        visit(chosen, JavaModelResolver.namespace(qualified), new JsonArray(), 0, variants, 0);
        if (variants.size() != 1 || !variants.getFirst().predicates().isEmpty()) return List.of();
        return variants.getFirst().visualModels();
    }

    /** An explicitly empty offhand context must not fall back to the main-hand mesh. */
    boolean contextEmpty(String identifier, String context) throws IOException {
        String qualified = JavaModelResolver.qualified(identifier, "minecraft");
        JsonObject node = definition(qualified);
        if (node == null) return false;
        if (!namespaced(node,"type","").equals("minecraft:select") || !property(node).equals("display_context")) return false;
        JsonObject branch = contextBranch(node,context);
        return branch != null && namespaced(branch,"type","").equals("minecraft:empty");
    }

    private JsonObject definition(String qualified) throws IOException {
        if (qualified.equals(lastIdentifier)) return lastNode;
        ResourceIndex.Asset asset = resources.find(itemPath(qualified)).orElse(null);
        if (asset != null && asset.size() > MAX_DEFINITION_BYTES)
            throw new IOException("Item definition exceeds its size limit: " + qualified);
        JsonObject node = asset == null ? null
                : requiredObject(JsonParser.parseString(asset.readUtf8()).getAsJsonObject(), "model");
        lastIdentifier = qualified;
        lastNode = node;
        return node;
    }

    private static final class VisitBudget {
        private int remaining = MAX_VISITED_NODES;
        private boolean compositeChild;

        void visit(int depth) throws IOException {
            if (depth > 64) throw new IOException("Item definition nesting exceeds 64 levels");
            if (--remaining < 0) throw new IOException("Item definition exceeds 4096 expanded nodes");
        }
    }

    private static JsonObject contextBranch(JsonObject node, String context) throws IOException {
        JsonArray cases = node.getAsJsonArray("cases");
        if (cases == null || cases.size() > MAX_VISITED_NODES) throw new IOException("Invalid display context case count");
        for (JsonElement element : cases) {
            JsonObject entry = element.getAsJsonObject();
            JsonElement when = entry.get("when");
            JsonArray values = when.isJsonArray() ? when.getAsJsonArray() : singleton(when);
            for (JsonElement value : values) {
                if (context.equals(value.getAsString())) return requiredObject(entry, "model");
            }
        }
        return node.has("fallback") ? requiredObject(node, "fallback") : null;
    }

    /**
     * Keep client-side use states out of Geyser's mapping predicates. For straightforward
     * weapon definitions, sample the authored range at the same stages as the attachable.
     * Complex/conditional variants retain the existing static mapping instead of guessing.
     */
    List<String> weaponStates(String identifier, String baseItem, Variant idle) throws IOException {
        // Shields keep their static conversion because Bedrock draws its own blocking pose.
        if (!Set.of("minecraft:bow", "minecraft:crossbow", "minecraft:trident").contains(baseItem)
                || !idle.predicates().isEmpty() || idle.visualModels().size() != 1) return List.of();
        String qualified = JavaModelResolver.qualified(identifier, "minecraft");
        JsonObject node = definition(qualified);
        if (node == null) return List.of();
        for (int i = 0; i < 16 && namespaced(node, "type", "").equals("minecraft:select")
                && property(node).equals("display_context"); i++) {
            node = contextBranch(node, "firstperson_righthand");
            if (node == null) return List.of();
        }
        if (!namespaced(node, "type", "").equals("minecraft:condition") || !property(node).equals("using_item"))
            return List.of();
        JsonObject active = requiredObject(node, "on_true");
        String namespace = JavaModelResolver.namespace(qualified);
        List<String> states = new ArrayList<>();
        List<Variant> resting = new ArrayList<>();
        visit(requiredObject(node, "on_false"), namespace, new JsonArray(), 0, resting, 0);
        // Crossbow idle selects charge_type: the uncharged mapping is its fallback.
        String rest = resting.stream().filter(v -> v.predicates().isEmpty() && v.visualModels().size() == 1)
                .map(Variant::visualModel).findFirst().orElse(idle.visualModel());
        states.add(rest);
        double[] samples = baseItem.equals("minecraft:trident") ? new double[]{0}
                : baseItem.equals("minecraft:crossbow") ? new double[]{0, .58, 1} : new double[]{0, .65, .9};
        for (double sample : samples) {
            JsonObject chosen = active;
            if (namespaced(active, "type", "").equals("minecraft:range_dispatch")) {
                String prop = property(active);
                if (!Set.of("use_duration", "crossbow/pull", "use_cycle").contains(prop)) return List.of();
                // use_duration is ticks; the standard bow definition scales by 0.05.
                double input = prop.equals("use_duration") ? sample * 20 : sample;
                if (active.has("scale")) input *= active.get("scale").getAsDouble();
                chosen = active.has("fallback") ? requiredObject(active, "fallback") : null;
                double best = -Double.MAX_VALUE, lowest = Double.MAX_VALUE;
                JsonObject first = null;
                for (JsonElement value : active.getAsJsonArray("entries")) {
                    JsonObject entry = value.getAsJsonObject();
                    double threshold = entry.get("threshold").getAsDouble();
                    if (threshold < lowest) { lowest = threshold; first = requiredObject(entry, "model"); }
                    if (threshold <= input + 1e-8 && threshold >= best) {
                        best = threshold; chosen = requiredObject(entry, "model");
                    }
                }
                if (chosen == null) chosen = first;
            }
            if (chosen == null) return List.of();
            List<Variant> variants = new ArrayList<>();
            visit(chosen, namespace, new JsonArray(), 0, variants, 0);
            if (variants.size() != 1 || !variants.getFirst().predicates().isEmpty()
                    || variants.getFirst().visualModels().size() != 1) return List.of();
            states.add(variants.getFirst().visualModel());
        }
        return List.copyOf(states);
    }

    private void visit(JsonObject node, String namespace, JsonArray predicates, int priority,
                       List<Variant> output, int depth) throws IOException {
        visit(node, namespace, predicates, priority, output, depth, new VisitBudget());
    }

    private void visit(JsonObject node, String namespace, JsonArray predicates, int priority,
                       List<Variant> output, int depth, VisitBudget budget) throws IOException {
        budget.visit(depth);
        String type = namespaced(node, "type", "minecraft:model");
        switch (type) {
            case "minecraft:model" -> {
                if (!node.has("model")) throw new IOException("minecraft:model node has no model identifier");
                output.add(new Variant(List.of(JavaModelResolver.itemModel(node.get("model").getAsString(), namespace, resources)),
                        predicates.deepCopy(), priority));
            }
            case "minecraft:condition" -> {
                if (!CONDITIONS.contains(property(node))) {
                    // Bedrock cannot tell: the usual state (not using, not selected, ...).
                    visit(requiredObject(node, "on_false"), namespace, predicates, priority, output, depth + 1, budget);
                    return;
                }
                JsonObject predicate = conditionPredicate(node, true);
                visit(requiredObject(node, "on_true"), namespace, append(predicates, predicate), priority + 1, output, depth + 1, budget);
                JsonObject inverse = predicate.deepCopy();
                inverse.addProperty("expected", false);
                visit(requiredObject(node, "on_false"), namespace, append(predicates, inverse), priority, output, depth + 1, budget);
            }
            case "minecraft:range_dispatch" -> {
                String property = property(node);
                JsonArray entries = node.has("entries") ? node.getAsJsonArray("entries") : new JsonArray();
                if (!RANGES.contains(property)) {
                    JsonObject usual = node.has("fallback") && node.get("fallback").isJsonObject() ? node.getAsJsonObject("fallback") : null;
                    double lowest = Double.MAX_VALUE;
                    if (usual == null) {
                        for (JsonElement entryValue : entries) {
                            JsonObject entry = entryValue.getAsJsonObject();
                            double threshold = entry.has("threshold") ? entry.get("threshold").getAsDouble() : 0;
                            if (threshold < lowest && entry.has("model") && entry.get("model").isJsonObject()) {
                                lowest = threshold;
                                usual = entry.getAsJsonObject("model");
                            }
                        }
                    }
                    if (usual != null) visit(usual, namespace, predicates, priority, output, depth + 1, budget);
                    return;
                }
                // Java takes the entry with the highest threshold the value reaches; Geyser matches every threshold
                // the value reaches and takes the highest priority, so the highest threshold gets it.
                if (entries.size() > MAX_VISITED_NODES) throw new IOException("Too many item range entries");
                List<JsonObject> ordered = new ArrayList<>(entries.size());
                for (JsonElement entryValue : entries) ordered.add(entryValue.getAsJsonObject());
                ordered.sort(java.util.Comparator.comparingDouble(entry -> entry.has("threshold") ? entry.get("threshold").getAsDouble() : 0));
                int rank = 1;
                for (JsonObject entry : ordered) {
                    JsonObject predicate = new JsonObject();
                    predicate.addProperty("type", "range_dispatch");
                    predicate.addProperty("property", property);
                    predicate.addProperty("threshold", entry.get("threshold").getAsDouble());
                    copy(node, predicate, "index", "normalize");
                    if (node.has("scale") && node.get("scale").getAsDouble() != 0) {
                        predicate.addProperty("threshold", entry.get("threshold").getAsDouble() / node.get("scale").getAsDouble());
                    }
                    visit(requiredObject(entry, "model"), namespace, append(predicates, predicate), priority + rank++,
                            output, depth + 1, budget);
                }
                if (node.has("fallback") && node.get("fallback").isJsonObject()) {
                    visit(node.getAsJsonObject("fallback"), namespace, predicates, priority, output, depth + 1, budget);
                }
            }
            case "minecraft:select" -> {
                String property = property(node);
                JsonArray cases = node.has("cases") ? node.getAsJsonArray("cases") : new JsonArray();
                if (!MATCHES.contains(property)) {
                    JsonObject usual = node.has("fallback") && node.get("fallback").isJsonObject() ? node.getAsJsonObject("fallback") : null;
                    if (usual == null && !cases.isEmpty() && cases.get(0).isJsonObject()) {
                        usual = requiredObject(cases.get(0).getAsJsonObject(), "model");
                    }
                    if (usual != null) visit(usual, namespace, predicates, priority, output, depth + 1, budget);
                    return;
                }
                for (JsonElement caseValue : cases) {
                    JsonObject selected = caseValue.getAsJsonObject();
                    JsonArray values = selected.get("when").isJsonArray()
                            ? selected.getAsJsonArray("when") : singleton(selected.get("when"));
                    for (JsonElement value : values) {
                        JsonObject predicate = new JsonObject();
                        predicate.addProperty("type", "match");
                        predicate.addProperty("property", property);
                        predicate.addProperty("value", value.getAsString());
                        copy(node, predicate, "index");
                        visit(requiredObject(selected, "model"), namespace, append(predicates, predicate), priority + 1,
                                output, depth + 1, budget);
                    }
                }
                if (node.has("fallback") && node.get("fallback").isJsonObject()) {
                    visit(node.getAsJsonObject("fallback"), namespace, predicates, priority, output, depth + 1, budget);
                }
            }
            case "minecraft:composite" -> {
                JsonArray models = node.has("models") ? node.getAsJsonArray("models") : new JsonArray();
                if (dynamicComposites && expandComposite(models, namespace, predicates, priority, output, depth, budget)) return;
                List<String> visualModels = new ArrayList<>();
                for (JsonElement child : models) collectStaticModels(child.getAsJsonObject(), namespace, visualModels, depth + 1, budget);
                if (!visualModels.isEmpty()) output.add(new Variant(List.copyOf(visualModels), predicates.deepCopy(), priority));
            }
            case "minecraft:special" -> {
                if (!node.has("base")) throw new IOException("Special item model has no base model");
                output.add(new Variant(List.of(JavaModelResolver.itemModel(node.get("base").getAsString(), namespace, resources)),
                        predicates.deepCopy(), priority));
            }
            case "minecraft:empty" -> {
                if (budget.compositeChild) output.add(new Variant(List.of(), predicates.deepCopy(), priority));
            }
            default -> throw new IOException("Unsupported item definition node: " + type);
        }
    }

    private boolean expandComposite(JsonArray models, String namespace, JsonArray predicates, int priority,
                                    List<Variant> output, int depth, VisitBudget budget) throws IOException {
        List<List<Variant>> children = new ArrayList<>();
        long count = 1;
        for (JsonElement child : models) {
            List<Variant> variants = new ArrayList<>();
            boolean previous = budget.compositeChild;
            budget.compositeChild = true;
            try {
                visit(child.getAsJsonObject(), namespace, new JsonArray(), 0, variants, depth + 1, budget);
            } finally {
                budget.compositeChild = previous;
            }
            if (variants.isEmpty() || variants.stream().allMatch(v -> v.visualModels().isEmpty() && v.predicates().isEmpty())) continue;
            count *= variants.size();
            if (count > 4096) return false;
            children.add(variants);
        }
        if (children.isEmpty()) return true;
        long[] weights = new long[children.size()];
        try {
            long weight = 1;
            for (int i = children.size() - 1; i >= 0; i--) {
                weights[i] = weight;
                int max = children.get(i).stream().mapToInt(Variant::priority).max().orElse(0);
                weight = Math.multiplyExact(weight, Math.addExact((long) max, 1));
            }
            List<Variant> expanded = new ArrayList<>();
            for (int combination = 0; combination < count; combination++) {
                int remainder = combination;
                int[] indices = new int[children.size()];
                for (int i = children.size() - 1; i >= 0; i--) {
                    indices[i] = remainder % children.get(i).size();
                    remainder /= children.get(i).size();
                }
                List<String> visuals = new ArrayList<>();
                JsonArray merged = predicates.deepCopy();
                long value = priority;
                boolean contradictory = false;
                for (int i = 0; i < children.size(); i++) {
                    Variant variant = children.get(i).get(indices[i]);
                    visuals.addAll(variant.visualModels());
                    if (visuals.size() > 256) return false;
                    value = Math.addExact(value, Math.multiplyExact((long) variant.priority(), weights[i]));
                    if (value > Integer.MAX_VALUE) return false;
                    for (JsonElement element : variant.predicates()) {
                        JsonObject predicate = element.getAsJsonObject();
                        boolean duplicate = false;
                        for (JsonElement existing : merged) {
                            JsonObject other = existing.getAsJsonObject();
                            if (other.equals(predicate)) duplicate = true;
                            if (contradicts(other, predicate)) contradictory = true;
                        }
                        if (!duplicate) merged.add(predicate.deepCopy());
                    }
                }
                if (!contradictory && !visuals.isEmpty()) expanded.add(new Variant(List.copyOf(visuals), merged, (int) value));
            }
            output.addAll(expanded);
            return true;
        } catch (ArithmeticException overflow) {
            return false;
        }
    }

    private static boolean contradicts(JsonObject left, JsonObject right) {
        if (!java.util.Objects.equals(left.get("type"), right.get("type"))
                || !java.util.Objects.equals(left.get("property"), right.get("property"))
                || !java.util.Objects.equals(left.get("component"), right.get("component"))) return false;
        int leftIndex = left.has("index") ? left.get("index").getAsInt() : 0;
        int rightIndex = right.has("index") ? right.get("index").getAsInt() : 0;
        if (leftIndex != rightIndex) return false;
        String type = left.get("type").getAsString();
        String key = type.equals("condition") ? "expected" : type.equals("match") ? "value" : null;
        return key != null && !java.util.Objects.equals(left.get(key), right.get(key));
    }

    private static JsonObject conditionPredicate(JsonObject node, boolean expected) throws IOException {
        JsonObject predicate = new JsonObject();
        predicate.addProperty("type", "condition");
        predicate.addProperty("property", property(node));
        predicate.addProperty("expected", expected);
        copy(node, predicate, "index", "component");
        return predicate;
    }

    private void collectStaticModels(JsonObject node, String namespace, List<String> output, int depth, VisitBudget budget) throws IOException {
        budget.visit(depth);
        String type = namespaced(node, "type", "minecraft:model");
        if (type.equals("minecraft:model")) {
            if (!node.has("model")) throw new IOException("Composite minecraft:model node has no model identifier");
            output.add(JavaModelResolver.itemModel(node.get("model").getAsString(), namespace, resources));
            return;
        }
        if (type.equals("minecraft:composite")) {
            if (!node.has("models") || !node.get("models").isJsonArray()) return;
            for (JsonElement child : node.getAsJsonArray("models")) {
                collectStaticModels(child.getAsJsonObject(), namespace, output, depth + 1, budget);
            }
            return;
        }
        if (type.equals("minecraft:condition") || type.equals("minecraft:select") || type.equals("minecraft:range_dispatch")) {
            if (resolvingIdentifier != null && noticedIdentifiers.add(resolvingIdentifier)) {
                notices.add("Item " + resolvingIdentifier + ": layers that change with item state show their default look; enable generation.dynamic-composite-items to follow Java");
            }
            String branch = type.equals("minecraft:condition") ? "on_false" : "fallback";
            if (node.has(branch)) collectStaticModels(requiredObject(node, branch), namespace, output, depth + 1, budget);
            return;
        }
        if (!type.equals("minecraft:empty")) throw new IOException("Dynamic node inside composite is unsupported: " + type);
    }

    /** The property under Geyser's name ({@code fishing_rod/cast} is {@code fishing_rod_cast}). */
    private static String property(JsonObject node) throws IOException {
        if (!node.has("property")) throw new IOException("Dynamic item node has no property");
        String value = node.get("property").getAsString();
        value = value.startsWith("minecraft:") ? value.substring("minecraft:".length()) : value;
        return switch (value) {
            case "fishing_rod/cast" -> "fishing_rod_cast";
            case "bundle/fullness" -> "bundle_fullness";
            default -> value;
        };
    }

    private static String namespaced(JsonObject node, String key, String fallback) {
        String value = node.has(key) ? node.get(key).getAsString() : fallback;
        return value.contains(":") ? value : "minecraft:" + value;
    }

    private static JsonObject requiredObject(JsonObject node, String key) throws IOException {
        if (!node.has(key) || !node.get(key).isJsonObject()) throw new IOException("Item definition node has no " + key + " object");
        return node.getAsJsonObject(key);
    }

    private static JsonArray append(JsonArray source, JsonObject predicate) {
        JsonArray result = source.deepCopy();
        result.add(predicate);
        return result;
    }

    private static JsonArray singleton(JsonElement value) {
        JsonArray result = new JsonArray();
        result.add(value);
        return result;
    }

    private static void copy(JsonObject source, JsonObject target, String... keys) {
        for (String key : keys) if (source.has(key)) target.add(key, source.get(key).deepCopy());
    }

    static String itemPath(String identifier) {
        String qualified = JavaModelResolver.qualified(identifier, "minecraft");
        int colon = qualified.indexOf(':');
        return "assets/" + qualified.substring(0, colon) + "/items/" + qualified.substring(colon + 1) + ".json";
    }

    record Variant(List<String> visualModels, JsonArray predicates, int priority) {
        String visualModel() { return visualModels.getFirst(); }
    }
}
