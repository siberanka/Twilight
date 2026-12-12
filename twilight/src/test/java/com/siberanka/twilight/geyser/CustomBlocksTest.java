package com.siberanka.twilight.geyser;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.geysermc.geyser.api.item.custom.v2.CustomItemBedrockOptions;

import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.ArrayList;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class CustomBlocksTest {
    @TempDir Path root;

    private static final String RUBY = """
            {"name":"twilight_note_block_aaaaaaaaaaaa","state":"minecraft:note_block[instrument=basedrum,note=3,powered=false]",
             "geometry":"minecraft:geometry.full_block","materials":{"up":{"texture":"twilight_b_aaaaaaaaaaaa_up","render_method":"opaque"}},
             "selection":[-8,0,-8,16,16,16],"collision":[[-8,0,-8,16,16,16]]}
            """;

    /** A proxy merges every server's blocks; the first server wins where two draw the same state differently. */
    @Test
    void mergesServersAndCountsDifferentShapes() throws Exception {
        Path lobby = pack("lobby.zip", "{\"format\":1,\"blocks\":[" + RUBY + "],\"items\":{\"twilight:paper_5\":\"twilight_note_block_aaaaaaaaaaaa\"}}");
        String plant = RUBY.replace("minecraft:geometry.full_block", "geometry.twilight_b_aaaaaaaaaaaa");
        Path survival = pack("survival.zip", "{\"format\":1,\"blocks\":[" + plant + "],\"items\":{}}");
        CustomBlocks.Merged merged = CustomBlocks.read(List.of(lobby, survival, root.resolve("missing.zip")));
        assertEquals(1, merged.blocks().size());
        assertEquals("minecraft:geometry.full_block", merged.blocks().getFirst().get("geometry").getAsString());
        assertEquals(1, merged.conflicts());
        assertEquals("twilight_note_block_aaaaaaaaaaaa", merged.items().get("twilight:paper_5"));
        assertNotEquals(merged.hash(), CustomBlocks.read(List.of(survival)).hash(), "a different shape needs a Geyser restart");
        assertEquals(merged.hash(), CustomBlocks.read(List.of(lobby, survival)).hash());
        assertTrue(CustomBlocks.read(List.of()).blocks().isEmpty());
    }

    /** The light a content plugin gives a block reaches Geyser's custom block; unlit blocks keep Bedrock's default. */
    @Test
    void lightReachesTheBedrockBlock() {
        JsonObject lit = JsonParser.parseString(RUBY).getAsJsonObject();
        assertEquals(0, CustomBlocks.light(lit));
        lit.addProperty("light", 8);
        assertEquals(8, CustomBlocks.light(lit));
        lit.addProperty("light", 40);
        assertEquals(15, CustomBlocks.light(lit));
        lit.addProperty("light", -3);
        assertEquals(0, CustomBlocks.light(lit));
        lit.addProperty("light", "bright");
        assertEquals(0, CustomBlocks.light(lit));
    }

    /** Pack content is untrusted on a proxy: malformed entries are skipped, never registered with Geyser. */
    @Test
    void rejectsMalformedEntries() {
        JsonObject valid = JsonParser.parseString(RUBY).getAsJsonObject();
        assertTrue(CustomBlocks.valid(valid));
        for (String[] change : new String[][]{{"name", "1digit"}, {"name", "Upper"}, {"state", "minecraft:note_block"},
                {"state", "minecraft:note_block[instrument=../../x]"}, {"geometry", "geometry with spaces"}}) {
            JsonObject copy = valid.deepCopy();
            copy.addProperty(change[0], change[1]);
            assertFalse(CustomBlocks.valid(copy), change[0] + "=" + change[1]);
        }
        JsonObject noMaterials = valid.deepCopy();
        noMaterials.add("materials", new JsonObject());
        assertFalse(CustomBlocks.valid(noMaterials));
    }

    @Test
    void turnsJavaRotationsTheBedrockWay() {
        assertEquals(0, CustomBlocks.bedrockRotation(0));
        assertEquals(270, CustomBlocks.bedrockRotation(90));
        assertEquals(180, CustomBlocks.bedrockRotation(180));
        assertEquals(90, CustomBlocks.bedrockRotation(270));
    }

    interface ExtendedOptions {
        Object icons();
        Integer defaultDyeableColor();
    }

    interface ExtendedBuilder {
        CustomItemBedrockOptions.Builder icons(Object icons);
        CustomItemBedrockOptions.Builder dyeable(int color);
    }

    @Test
    void resolvesAvailableOptionAccess() {
        assertSame(CustomBlocks.OptionAccess.LEGACY, CustomBlocks.OptionAccess.resolve(
                CustomItemBedrockOptions.class, CustomItemBedrockOptions.Builder.class));
        assertTrue(extendedAccess().extended());
    }

    @Test
    void copiesLegacyOptions() {
        Builders builders = new Builders(false);
        CustomBlocks.copyOptions(options(null, null, null, null), builders, CustomBlocks.OptionAccess.LEGACY, () -> { });
        assertEquals(List.of("allowOffhand(true)", "displayHandheld(false)", "protectionValue(3)", "icon(stone)"), builders.calls.getFirst());
    }

    @Test
    void copiesExtendedOptions() {
        Object marker = new Object();
        Builders builders = new Builders(false);
        CustomBlocks.copyOptions(options(marker, 0, "demo", Set.of("demo:tag")), builders, extendedAccess(), () -> { });
        assertSame(marker, builders.icons);
        assertTrue(builders.calls.getFirst().contains("dyeable(0)"));
        assertTrue(builders.calls.getFirst().contains("creativeGroup(demo)"));
        assertTrue(builders.calls.getFirst().contains("tags([demo:tag])"));
        assertTrue(builders.calls.getFirst().stream().anyMatch(call -> call.startsWith("icons(")));
        assertFalse(builders.calls.getFirst().stream().anyMatch(call -> call.startsWith("icon(")));
    }

    @Test
    void copiesNullableAndNonzeroDyeColors() {
        Builders absent = new Builders(false);
        CustomBlocks.copyOptions(options(null, null, null, null), absent, extendedAccess(), () -> { });
        assertFalse(absent.calls.getFirst().stream().anyMatch(call -> call.startsWith("dyeable(")));
        Builders colored = new Builders(false);
        CustomBlocks.copyOptions(options(null, 0x12ABCD, null, null), colored, extendedAccess(), () -> { });
        assertTrue(colored.calls.getFirst().contains("dyeable(1223629)"));
    }

    @Test
    void fallsBackToFreshLegacyBuilder() {
        Builders builders = new Builders(true);
        AtomicInteger warnings = new AtomicInteger();
        CustomItemBedrockOptions.Builder result = CustomBlocks.copyOptions(options(new Object(), 0, null, null),
                builders, extendedAccess(), warnings::incrementAndGet);
        assertEquals(2, builders.instances.size());
        assertNotSame(builders.instances.getFirst(), result);
        assertSame(builders.instances.get(1), result);
        assertEquals(List.of("allowOffhand(true)", "displayHandheld(false)", "protectionValue(3)", "icon(stone)"), builders.calls.get(1));
        assertEquals(1, warnings.get());
    }

    @Test
    void warnsOnceAndContinuesUsingExtendedAccess() {
        AtomicBoolean warned = new AtomicBoolean();
        AtomicInteger warnings = new AtomicInteger();
        Runnable warnOnce = () -> { if (warned.compareAndSet(false, true)) warnings.incrementAndGet(); };
        CustomItemBedrockOptions options = options(new Object(), 0, null, null);
        CustomBlocks.copyOptions(options, new Builders(true), extendedAccess(), warnOnce);
        CustomBlocks.copyOptions(options, new Builders(true), extendedAccess(), warnOnce);
        Builders working = new Builders(false);
        CustomItemBedrockOptions.Builder result = CustomBlocks.copyOptions(options, working, extendedAccess(), warnOnce);
        assertEquals(1, warnings.get());
        assertSame(working.instances.getFirst(), result);
        assertTrue(working.calls.getFirst().contains("dyeable(0)"));
        assertTrue(working.calls.getFirst().stream().anyMatch(call -> call.startsWith("icons(")));
    }

    private static CustomBlocks.OptionAccess extendedAccess() {
        return CustomBlocks.OptionAccess.resolve(ExtendedOptions.class, ExtendedBuilder.class);
    }

    private static CustomItemBedrockOptions options(Object icons, Integer color, String group, Set<String> tags) {
        return (CustomItemBedrockOptions) Proxy.newProxyInstance(CustomBlocksTest.class.getClassLoader(),
                new Class<?>[]{CustomItemBedrockOptions.class, ExtendedOptions.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "icon" -> "stone";
                    case "icons" -> icons;
                    case "defaultDyeableColor" -> color;
                    case "allowOffhand" -> true;
                    case "displayHandheld" -> false;
                    case "protectionValue" -> 3;
                    case "creativeGroup" -> group;
                    case "tags" -> tags;
                    default -> null;
                });
    }

    private static final class Builders implements Supplier<CustomItemBedrockOptions.Builder> {
        final List<CustomItemBedrockOptions.Builder> instances = new ArrayList<>();
        final List<List<String>> calls = new ArrayList<>();
        final boolean failDyeable;
        Object icons;

        Builders(boolean failDyeable) {
            this.failDyeable = failDyeable;
        }

        @Override
        public CustomItemBedrockOptions.Builder get() {
            List<String> recorded = new ArrayList<>();
            calls.add(recorded);
            CustomItemBedrockOptions.Builder builder = (CustomItemBedrockOptions.Builder) Proxy.newProxyInstance(
                    CustomBlocksTest.class.getClassLoader(), new Class<?>[]{CustomItemBedrockOptions.Builder.class, ExtendedBuilder.class},
                    (proxy, method, args) -> {
                        recorded.add(method.getName() + "(" + (args == null ? "" : args[0]) + ")");
                        if (method.getName().equals("icons")) icons = args[0];
                        if (method.getName().equals("dyeable") && failDyeable) throw new IllegalStateException();
                        return method.getName().equals("build") ? null : proxy;
                    });
            instances.add(builder);
            return builder;
        }
    }

    private Path pack(String name, String blocks) throws Exception {
        Path pack = root.resolve(name);
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(pack))) {
            zip.putNextEntry(new ZipEntry(CustomBlocks.PATH));
            zip.write(blocks.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return pack;
    }
}
