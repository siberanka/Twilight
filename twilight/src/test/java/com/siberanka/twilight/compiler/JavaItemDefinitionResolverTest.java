/*
 * Copyright (c) 2026 siberanka.
 * Licensed under the Twilight License (PolyForm Noncommercial 1.0.0 with additional terms); see LICENSE.
 */
package com.siberanka.twilight.compiler;

import com.siberanka.twilight.config.TwilightConfig;
import com.siberanka.twilight.source.ContentSource;
import com.siberanka.twilight.source.ResourceIndex;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Item definitions as CraftEngine and other content plugins write them (1.21.4+), resolved into variants Geyser's
 * item mappings accept.
 */
class JavaItemDefinitionResolverTest {
    private static final String C1 = "broken", C2 = "damaged", R = "damage";
    @TempDir Path root;

    private void write(String path, String text) throws Exception {
        Path file = root.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }

    private List<JavaItemDefinitionResolver.Variant> resolve(String item) throws Exception {
        return resolve(item, false);
    }

    private List<JavaItemDefinitionResolver.Variant> resolve(String item, boolean enabled) throws Exception {
        try (ResourceIndex index = ResourceIndex.build(List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, root, 1)),
                new TwilightConfig(false, true, false, false, 40, 100, 10_000_000, 1000, false, false, List.of(),
                        "auto", false, false, 3))) {
            return enabled ? new JavaItemDefinitionResolver(index, true).resolve(item) : new JavaItemDefinitionResolver(index).resolve(item);
        }
    }

    private static List<String> select(List<JavaItemDefinitionResolver.Variant> variants, Map<String, Object> state) {
        JavaItemDefinitionResolver.Variant best = null;
        int ties = 0;
        for (var variant : variants) {
            boolean matches = true;
            for (var element : variant.predicates()) {
                var predicate = element.getAsJsonObject();
                Object value = state.get(predicate.get("property").getAsString());
                boolean holds = switch (predicate.get("type").getAsString()) {
                    case "condition" -> java.util.Objects.equals(value, predicate.get("expected").getAsBoolean());
                    case "range_dispatch" -> ((Number) value).doubleValue() >= predicate.get("threshold").getAsDouble();
                    case "match" -> java.util.Objects.equals(value, predicate.get("value").getAsString());
                    default -> false;
                };
                matches &= holds;
            }
            if (matches && (best == null || variant.priority() > best.priority())) {
                best = variant;
                ties = 1;
            } else if (matches && variant.priority() == best.priority()) {
                ties++;
            }
        }
        assertNotNull(best);
        assertEquals(1, ties);
        return best.visualModels();
    }

    private void conditionsFixture() throws Exception {
        write("assets/demo/items/composite.json", """
                {"model":{"type":"composite","models":[
                  {"type":"condition","property":"broken","on_true":{"type":"model","model":"demo:item/hurt_body"},"on_false":{"type":"model","model":"demo:item/body"}},
                  {"type":"condition","property":"broken","on_true":{"type":"model","model":"demo:item/hurt_eyes"},"on_false":{"type":"model","model":"demo:item/eyes"}},
                  {"type":"condition","property":"damaged","on_true":{"type":"model","model":"demo:item/hat"},"on_false":{"type":"empty"}}]}}
                """);
        for (String name : List.of("hurt_body", "body", "hurt_eyes", "eyes", "hat")) model(name);
    }

    private void model(String name) throws Exception {
        write("assets/demo/models/item/" + name + ".json", "{\"parent\":\"item/generated\"}");
    }

    @Test void dynamicCompositeConditionsKeepEveryLayer() throws Exception {
        conditionsFixture();
        var variants = resolve("demo:composite", true);
        assertEquals(4, variants.size());
        assertEquals(List.of("demo:item/body", "demo:item/eyes"), select(variants, Map.of(C1, false, C2, false)));
        assertEquals(List.of("demo:item/hurt_body", "demo:item/hurt_eyes"), select(variants, Map.of(C1, true, C2, false)));
        assertEquals(List.of("demo:item/body", "demo:item/eyes", "demo:item/hat"), select(variants, Map.of(C1, false, C2, true)));
        assertEquals(List.of("demo:item/hurt_body", "demo:item/hurt_eyes", "demo:item/hat"), select(variants, Map.of(C1, true, C2, true)));
        assertEquals(Set.of(0, 1, 6, 7), variants.stream().map(JavaItemDefinitionResolver.Variant::priority).collect(java.util.stream.Collectors.toSet()));
        for (var variant : variants) {
            int expected = switch (String.join(",", variant.visualModels())) {
                case "demo:item/body,demo:item/eyes" -> 0;
                case "demo:item/body,demo:item/eyes,demo:item/hat" -> 1;
                case "demo:item/hurt_body,demo:item/hurt_eyes" -> 6;
                case "demo:item/hurt_body,demo:item/hurt_eyes,demo:item/hat" -> 7;
                default -> throw new AssertionError(variant);
            };
            assertEquals(expected, variant.priority());
        }
    }

    @Test void dynamicCompositeRangesUseEachChildsHighestReachedEntry() throws Exception {
        write("assets/demo/items/composite.json", """
                {"model":{"type":"composite","models":[{"type":"model","model":"demo:item/base"},
                {"type":"range_dispatch","property":"damage","entries":[{"threshold":3,"model":{"type":"model","model":"demo:item/full"}}],"fallback":{"type":"model","model":"demo:item/jar"}},
                {"type":"range_dispatch","property":"damage","entries":[{"threshold":1,"model":{"type":"model","model":"demo:item/one"}},{"threshold":2,"model":{"type":"model","model":"demo:item/two"}},{"threshold":3,"model":{"type":"model","model":"demo:item/three"}}],"fallback":{"type":"empty"}}]}}
                """);
        for (String name : List.of("base", "full", "jar", "one", "two", "three")) model(name);
        var variants = resolve("demo:composite", true);
        assertEquals(8, variants.size());
        assertEquals(List.of("demo:item/base", "demo:item/jar"), select(variants, Map.of(R, 0)));
        assertEquals(List.of("demo:item/base", "demo:item/jar", "demo:item/one"), select(variants, Map.of(R, 1)));
        assertEquals(List.of("demo:item/base", "demo:item/jar", "demo:item/two"), select(variants, Map.of(R, 2)));
        assertEquals(List.of("demo:item/base", "demo:item/full", "demo:item/three"), select(variants, Map.of(R, 3)));
        assertEquals(List.of("demo:item/base", "demo:item/full", "demo:item/three"), select(variants, Map.of(R, 4)));
    }

    @Test void dynamicCompositeIsOffByDefault() throws Exception {
        conditionsFixture();
        try (ResourceIndex index = ResourceIndex.build(List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, root, 1)),
                new TwilightConfig(false, true, false, false, 40, 100, 10_000_000, 1000, false, false, List.of(),
                        "auto", false, false, 3))) {
            var resolver = new JavaItemDefinitionResolver(index);
            var variants = resolver.resolve("demo:composite");
            assertEquals(1, variants.size());
            assertEquals(List.of("demo:item/body", "demo:item/eyes"), variants.getFirst().visualModels());
            assertEquals(1, resolver.notices().size());
            assertTrue(resolver.notices().getFirst().contains("demo:composite"));
            assertTrue(resolver.notices().getFirst().contains("generation.dynamic-composite-items"));
        }
    }

    @Test void compositeSelectWithoutFallbackOmitsLayer() throws Exception {
        write("assets/demo/items/composite.json", "{\"model\":{\"type\":\"composite\",\"models\":[{\"type\":\"model\",\"model\":\"demo:item/body\"},{\"type\":\"select\",\"property\":\"charge_type\",\"cases\":[]}]}}");
        assertEquals(List.of("demo:item/body"), resolve("demo:composite").getFirst().visualModels());
    }

    @Test void compositeUnsupportedNodeStillThrows() throws Exception {
        write("assets/demo/items/composite.json", "{\"model\":{\"type\":\"composite\",\"models\":[{\"type\":\"minecraft:bundle/selected_item\"}]}}");
        assertThrows(java.io.IOException.class, () -> resolve("demo:composite"));
    }

    @Test void dynamicCompositeOverTheCapFallsBack() throws Exception {
        StringBuilder json = new StringBuilder("{\"model\":{\"type\":\"composite\",\"models\":[");
        for (String prefix : List.of("a", "b")) {
            if (prefix.equals("b")) json.append(',');
            json.append("{\"type\":\"range_dispatch\",\"property\":\"damage\",\"entries\":[");
            for (int i = 1; i <= 65; i++) {
                if (i > 1) json.append(',');
                json.append("{\"threshold\":").append(i).append(",\"model\":{\"type\":\"model\",\"model\":\"demo:item/").append(prefix).append(i).append("\"}}");
                model(prefix + i);
            }
            json.append("],\"fallback\":{\"type\":\"empty\"}}");
        }
        json.append("]}}");
        write("assets/demo/items/composite.json", json.toString());
        var off = assertThrows(java.io.IOException.class, () -> resolve("demo:composite"));
        var on = assertThrows(java.io.IOException.class, () -> resolve("demo:composite", true));
        assertEquals(off.getMessage(), on.getMessage());
        assertTrue(on.getMessage().contains("no renderable model"));
    }

    /** Every property in the result is one Geyser's item mappings know; a definition naming another is refused whole. */
    private static void assertGeyserAccepts(List<JavaItemDefinitionResolver.Variant> variants) {
        for (var variant : variants) {
            for (var element : variant.predicates()) {
                var predicate = element.getAsJsonObject();
                String type = predicate.get("type").getAsString(), property = predicate.get("property").getAsString();
                Set<String> known = switch (type) {
                    case "condition" -> JavaItemDefinitionResolver.CONDITIONS;
                    case "match" -> JavaItemDefinitionResolver.MATCHES;
                    case "range_dispatch" -> JavaItemDefinitionResolver.RANGES;
                    default -> Set.of();
                };
                assertTrue(known.contains(property), type + " " + property + " is not a Geyser property");
            }
        }
    }

    /** CraftEngine's topaz crossbow: pulling while used, charge type otherwise. */
    @Test void crossbowsKeepTheChargeAndShowTheIdleModelForPulling() throws Exception {
        write("assets/default/items/topaz_crossbow.json", """
                {"model":{"type":"minecraft:condition","property":"minecraft:using_item",
                  "on_true":{"type":"minecraft:range_dispatch","property":"minecraft:crossbow/pull","entries":[
                    {"threshold":0.58,"model":{"type":"minecraft:model","model":"default:item/topaz_crossbow_pulling_1"}},
                    {"threshold":1.0,"model":{"type":"minecraft:model","model":"default:item/topaz_crossbow_pulling_2"}}],
                    "fallback":{"type":"minecraft:model","model":"default:item/topaz_crossbow_pulling_0"}},
                  "on_false":{"type":"minecraft:select","property":"minecraft:charge_type","cases":[
                    {"when":"arrow","model":{"type":"minecraft:model","model":"default:item/topaz_crossbow_arrow"}},
                    {"when":"rocket","model":{"type":"minecraft:model","model":"default:item/topaz_crossbow_firework"}}],
                    "fallback":{"type":"minecraft:model","model":"default:item/topaz_crossbow"}}}}
                """);
        var variants = resolve("default:topaz_crossbow");
        assertGeyserAccepts(variants);
        assertEquals(3, variants.size(), variants.toString());
        assertTrue(variants.stream().anyMatch(v -> v.visualModels().equals(List.of("default:item/topaz_crossbow"))
                && v.predicates().isEmpty()), "the idle model without a predicate");
        assertTrue(variants.stream().noneMatch(v -> v.visualModels().getFirst().contains("pulling")),
                "Bedrock cannot tell the pull: the idle state is used");
    }

    @Test void modernWeaponStatesAreKeptSeparatelyFromMappings() throws Exception {
        write("assets/demo/items/bow.json", """
                {"model":{"type":"condition","property":"using_item",
                  "on_false":{"type":"model","model":"demo:idle"},
                  "on_true":{"type":"range_dispatch","property":"use_duration","scale":0.05,
                    "fallback":{"type":"model","model":"demo:pull0"},
                    "entries":[{"threshold":0.65,"model":{"type":"model","model":"demo:pull1"}}]}}}
                """);
        write("assets/demo/items/trident.json", """
                {"model":{"type":"condition","property":"using_item",
                  "on_false":{"type":"model","model":"demo:idle"},
                  "on_true":{"type":"model","model":"demo:throwing"}}}
                """);
        try (ResourceIndex index = ResourceIndex.build(List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, root, 1)),
                new TwilightConfig(false, true, false, false, 40, 100, 10_000_000, 1000, false, false, List.of(),
                        "auto", false, false, 3))) {
            var resolver = new JavaItemDefinitionResolver(index);
            var bow = resolver.resolve("demo:bow").getFirst();
            assertTrue(bow.predicates().isEmpty());
            assertEquals(List.of("demo:idle", "demo:pull0", "demo:pull1", "demo:pull1"),
                    resolver.weaponStates("demo:bow", "minecraft:bow", bow));
            assertEquals(List.of("demo:idle", "demo:throwing"),
                    resolver.weaponStates("demo:trident", "minecraft:trident", resolver.resolve("demo:trident").getFirst()));
            assertTrue(resolver.weaponStates("demo:bow", "minecraft:stick", bow).isEmpty());
        }
    }

    @Test void fishingRodsUseGeysersPropertyName() throws Exception {
        write("assets/default/items/topaz_rod.json", """
                {"model":{"type":"minecraft:condition","property":"minecraft:fishing_rod/cast",
                  "on_true":{"type":"minecraft:model","model":"default:item/topaz_rod_cast"},
                  "on_false":{"type":"minecraft:model","model":"default:item/topaz_rod"}}}
                """);
        var variants = resolve("default:topaz_rod");
        assertGeyserAccepts(variants);
        assertEquals(2, variants.size());
        assertTrue(variants.toString().contains("fishing_rod_cast"));
    }

    /** CraftEngine's spear shows a flat icon in menus and a 3D model in hand: Bedrock gets the hand model. */
    @Test void displayContextBecomesTheFallback() throws Exception {
        write("assets/default/items/topaz_spear.json", """
                {"model":{"type":"minecraft:select","property":"minecraft:display_context","cases":[
                  {"when":["gui","ground","fixed"],"model":{"type":"minecraft:model","model":"default:item/topaz_spear"}}],
                  "fallback":{"type":"minecraft:model","model":"default:item/topaz_spear_in_hand"}}}
                """);
        var variants = resolve("default:topaz_spear");
        assertGeyserAccepts(variants);
        assertEquals(List.of("default:item/topaz_spear_in_hand"), variants.getFirst().visualModels());
        assertEquals(1, variants.size());
    }

    @Test void bowsWithoutAFallbackUseTheLowestEntry() throws Exception {
        write("assets/default/items/topaz_bow.json", """
                {"model":{"type":"minecraft:condition","property":"minecraft:using_item",
                  "on_true":{"type":"minecraft:range_dispatch","property":"minecraft:use_duration","scale":0.05,"entries":[
                    {"threshold":0.65,"model":{"type":"minecraft:model","model":"default:item/topaz_bow_pulling_1"}},
                    {"threshold":0.0,"model":{"type":"minecraft:model","model":"default:item/topaz_bow_pulling_0"}}]},
                  "on_false":{"type":"minecraft:model","model":"default:item/topaz_bow"}}}
                """);
        var variants = resolve("default:topaz_bow");
        assertGeyserAccepts(variants);
        assertEquals(List.of("default:item/topaz_bow"), variants.getFirst().visualModels());
    }

    /** Java reads a model without a namespace as minecraft:, also in another namespace's item definition. */
    @Test void modelsWithoutANamespaceAreMinecraftsAsOnJava() throws Exception {
        write("assets/default/items/chinese_lantern.json", """
                {"oversized_in_gui":true,"model":{"type":"model","model":"block/custom/chinese_lantern"}}
                """);
        write("assets/minecraft/models/block/custom/chinese_lantern.json", "{\"parent\":\"block/cube_all\"}");
        assertEquals(List.of("minecraft:block/custom/chinese_lantern"), resolve("default:chinese_lantern").getFirst().visualModels());
        // A pack that relied on the old reading (the model only in the definition's namespace) keeps working.
        write("assets/demo/items/lamp.json", "{\"model\":{\"type\":\"model\",\"model\":\"item/lamp\"}}");
        write("assets/demo/models/item/lamp.json", "{\"parent\":\"item/generated\"}");
        assertEquals(List.of("demo:item/lamp"), resolve("demo:lamp").getFirst().visualModels());
        // Vanilla parents stay vanilla.
        write("assets/demo/items/plain.json", "{\"model\":{\"type\":\"model\",\"model\":\"item/stick\"}}");
        assertEquals(List.of("minecraft:item/stick"), resolve("demo:plain").getFirst().visualModels());
    }
}
