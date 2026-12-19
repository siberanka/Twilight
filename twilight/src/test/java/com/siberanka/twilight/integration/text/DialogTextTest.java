/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.text;

import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.nbt.NbtType;
import org.geysermc.mcprotocollib.protocol.data.game.RegistryEntry;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.UnaryOperator;

import static org.junit.jupiter.api.Assertions.*;

class DialogTextTest {
    private static final NbtMap MARKER = NbtMap.builder().putString("marker", "rewritten").build();
    private static final UnaryOperator<Object> TEXT = tag -> tag instanceof String ? "X:" + tag : MARKER;

    private static NbtMap text(String key, String value) {
        return NbtMap.builder().putString(key, value).build();
    }

    private static RegistryEntry registryEntry(String id, NbtMap data) throws ReflectiveOperationException {
        for (var constructor : RegistryEntry.class.getConstructors()) {
            if (constructor.getParameterCount() == 2) {
                Object key = constructor.getParameterTypes()[0].getMethod("key", String.class).invoke(null, id);
                return (RegistryEntry) constructor.newInstance(key, data);
            }
        }
        throw new NoSuchMethodException("RegistryEntry constructor");
    }

    @Test
    void registryEntriesRewriteOnlyDialogsWithData() throws ReflectiveOperationException {
        RegistryEntry original = registryEntry("demo:menu", text("title", "Old"));
        RegistryEntry known = registryEntry("demo:known", null);
        List<RegistryEntry> entries = List.of(original, known);
        List<Object> result = DialogText.registryEntries(entries, map -> "Old".equals(map.get("title"))
                ? NbtMap.builder().putString("title", "New").build() : map);
        assertEquals(2, result.size());
        Object data = RegistryEntry.class.getMethod("getData").invoke(result.get(0));
        assertEquals("New", ((NbtMap) data).get("title"));
        Object id = RegistryEntry.class.getMethod("getId").invoke(original);
        assertSame(id, RegistryEntry.class.getMethod("getId").invoke(result.get(0)));
        assertSame(known, result.get(1));
    }

    @Test
    void registryEntriesReturnSameListWhenUnchanged() throws ReflectiveOperationException {
        List<RegistryEntry> entries = List.of(registryEntry("demo:menu", text("title", "Old")));
        assertSame(entries, DialogText.registryEntries(entries, map -> map));
    }

    @Test
    void noticePreservesActionAndSettings() {
        NbtMap command = text("command", "/hello");
        NbtMap button = NbtMap.builder().putString("label", "go").putString("tooltip", "tip")
                .putCompound("action", command).putInt("width", 40).build();
        NbtMap original = NbtMap.builder().putString("title", "title").putString("external_title", "outside")
                .putList("body", NbtType.COMPOUND, List.of(text("contents", "one"), text("contents", "two")))
                .putCompound("action", button).putString("after_action", "close").putBoolean("can_close_with_escape", true).build();
        NbtMap result = DialogText.rewrite(original, TEXT);
        assertEquals("X:title", result.get("title"));
        assertEquals("X:outside", result.get("external_title"));
        assertEquals(List.of(text("contents", "X:one"), text("contents", "X:two")), result.getList("body", NbtType.COMPOUND));
        NbtMap changed = result.getCompound("action");
        assertEquals("X:go", changed.get("label"));
        assertEquals("X:tip", changed.get("tooltip"));
        assertEquals(command, changed.get("action"));
        assertEquals(40, changed.get("width"));
        assertEquals("close", result.get("after_action"));
        assertEquals(original.get("can_close_with_escape"), result.get("can_close_with_escape"));
    }

    @Test
    void confirmationPreservesCommands() {
        NbtMap action = text("command", "/run");
        NbtMap button = NbtMap.builder().putString("label", "choice").putCompound("action", action).build();
        NbtMap result = DialogText.rewrite(NbtMap.builder().putCompound("yes", button).putCompound("no", button).build(), TEXT);
        for (String key : List.of("yes", "no")) {
            assertEquals("X:choice", result.getCompound(key).get("label"));
            assertEquals(action, result.getCompound(key).get("action"));
        }
    }

    @Test
    void multiActionRewritesButtons() {
        NbtMap original = NbtMap.builder().putList("actions", NbtType.COMPOUND,
                List.of(text("label", "a"), text("label", "b"))).putCompound("exit_action", text("label", "exit"))
                .putInt("columns", 2).build();
        NbtMap result = DialogText.rewrite(original, TEXT);
        assertEquals(List.of(text("label", "X:a"), text("label", "X:b")), result.getList("actions", NbtType.COMPOUND));
        assertEquals("X:exit", result.getCompound("exit_action").get("label"));
        assertEquals(2, result.get("columns"));
    }

    @Test
    void inputLabelsAndOptionDisplaysOnly() {
        NbtMap option = NbtMap.builder().putString("id", "id").putString("display", "shown").putBoolean("initial", true).build();
        NbtMap input = NbtMap.builder().putString("label", "label").putString("key", "key")
                .putString("label_format", "format").putList("options", NbtType.COMPOUND, List.of(option)).build();
        NbtMap strings = NbtMap.builder().putString("label", "other").putList("options", NbtType.STRING, List.of("id")).build();
        NbtMap original = NbtMap.builder().putList("inputs", NbtType.COMPOUND, List.of(input, input, input, input, strings)).build();
        var inputs = DialogText.rewrite(original, TEXT).getList("inputs", NbtType.COMPOUND);
        for (int i = 0; i < 4; i++) {
            assertEquals("X:label", inputs.get(i).get("label"));
            assertEquals("key", inputs.get(i).get("key"));
            assertEquals("format", inputs.get(i).get("label_format"));
            NbtMap changed = inputs.get(i).getList("options", NbtType.COMPOUND).getFirst();
            assertEquals("X:shown", changed.get("display"));
            assertEquals("id", changed.get("id"));
            assertEquals(option.get("initial"), changed.get("initial"));
        }
        assertEquals(List.of("id"), inputs.get(4).getList("options", NbtType.STRING));
    }

    @Test
    void inlineDialogsStopAfterDepthEightAndIdsStayUntouched() {
        NbtMap nested = text("title", "nine");
        for (int i = 8; i >= 0; i--) {
            nested = NbtMap.builder().putString("title", "depth" + i).putList("dialogs", NbtType.COMPOUND, List.of(nested)).build();
        }
        NbtMap current = DialogText.rewrite(nested, TEXT);
        for (int i = 0; i <= 8; i++) {
            assertEquals("X:depth" + i, current.get("title"));
            current = current.getList("dialogs", NbtType.COMPOUND).getFirst();
        }
        assertEquals("nine", current.get("title"));
        NbtMap ids = NbtMap.builder().putList("dialogs", NbtType.STRING, List.of("example:id")).build();
        assertSame(ids, DialogText.rewrite(ids, TEXT));
    }

    @Test
    void singleNestedDialogCompound() {
        NbtMap list = NbtMap.builder().putString("title", "list")
                .putCompound("dialogs", NbtMap.builder().putString("title", "inner").putString("external_title", "outer").build()).build();
        NbtMap nested = DialogText.rewrite(list, TEXT).getCompound("dialogs");
        assertEquals("X:inner", nested.get("title"));
        assertEquals("X:outer", nested.get("external_title"));
    }

    @Test
    void itemDescriptionAndCompoundText() {
        NbtMap item = text("id", "minecraft:stone");
        NbtMap body = NbtMap.builder().putCompound("description", NbtMap.builder().putCompound("contents", text("text", "description")).build())
                .putCompound("item", item).build();
        NbtMap result = DialogText.rewrite(NbtMap.builder().putCompound("body", body).build(), TEXT).getCompound("body");
        assertEquals(MARKER, result.getCompound("description").get("contents"));
        assertEquals(item, result.get("item"));
    }

    @Test
    void unknownKeysAndUnchangedTextKeepInstance() {
        NbtMap original = NbtMap.builder().putString("title", "title").putCompound("unknown", text("label", "untouched")).build();
        assertSame(original, DialogText.rewrite(original, UnaryOperator.identity()));
        assertEquals(original.get("unknown"), DialogText.rewrite(original, TEXT).get("unknown"));
    }

    @Test
    void nonTextValuesAreUntouched() {
        NbtMap original = NbtMap.builder().putInt("title", 7).putCompound("action", NbtMap.builder().putInt("label", 3).build()).build();
        assertSame(original, DialogText.rewrite(original, TEXT));
    }
}
