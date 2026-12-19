/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.text;

import org.cloudburstmc.nbt.NbtList;
import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.nbt.NbtType;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/** Rewrites dialog titles, body text, button text and input labels; identifiers, actions and other data stay untouched. */
final class DialogText {
    private DialogText() {}

    static NbtMap rewrite(NbtMap dialog, UnaryOperator<Object> text) {
        return dialog(dialog, text, 0);
    }

    /**
     * Rewrites dialogs in registry entries while preserving unchanged entries and lists.
     */
    @SuppressWarnings("unchecked")
    static List<Object> registryEntries(List<?> entries, UnaryOperator<NbtMap> dialog) throws ReflectiveOperationException {
        List<Object> result = new ArrayList<>();
        boolean changed = false;
        for (Object entry : entries) {
            Object data = entry.getClass().getMethod("getData").invoke(entry);
            Object replacement = entry;
            if (data instanceof NbtMap map) {
                NbtMap rewritten = dialog.apply(map);
                if (rewritten != map) {
                    Object id = entry.getClass().getMethod("getId").invoke(entry);
                    replacement = null;
                    for (var constructor : entry.getClass().getConstructors()) {
                        if (constructor.getParameterCount() == 2) {
                            replacement = constructor.newInstance(id, rewritten);
                            break;
                        }
                    }
                    if (replacement == null) throw new NoSuchMethodException("RegistryEntry constructor");
                    changed = true;
                }
            }
            result.add(replacement);
        }
        return changed ? result : (List<Object>) entries;
    }

    private static NbtMap dialog(NbtMap map, UnaryOperator<Object> text, int depth) {
        NbtMap result = fields(map, text, "title", "external_title");
        result = child(result, "body", value -> value instanceof NbtMap body
                ? body(body, text) : maps(value, body -> body(body, text)));
        for (String key : List.of("action", "yes", "no", "exit_action")) {
            result = child(result, key, value -> value instanceof NbtMap button
                    ? fields(button, text, "label", "tooltip") : value);
        }
        result = child(result, "actions", value -> maps(value, button -> fields(button, text, "label", "tooltip")));
        result = child(result, "inputs", value -> maps(value, input -> input(input, text)));
        if (depth < 8) {
            // The holder-set codec sends a one-element list as a bare compound.
            result = child(result, "dialogs", value -> value instanceof NbtMap single
                    ? dialog(single, text, depth + 1)
                    : maps(value, nested -> dialog(nested, text, depth + 1)));
        }
        return result;
    }

    private static NbtMap body(NbtMap map, UnaryOperator<Object> text) {
        NbtMap result = fields(map, text, "contents");
        return child(result, "description", value -> value instanceof NbtMap description
                ? fields(description, text, "contents") : value);
    }

    private static NbtMap input(NbtMap map, UnaryOperator<Object> text) {
        NbtMap result = fields(map, text, "label");
        return child(result, "options", value -> maps(value, option -> fields(option, text, "display")));
    }

    private static NbtMap fields(NbtMap map, UnaryOperator<Object> text, String... keys) {
        NbtMap result = map;
        for (String key : keys) {
            result = child(result, key, value -> value instanceof String || value instanceof NbtMap || value instanceof NbtList<?>
                    ? text.apply(value) : value);
        }
        return result;
    }

    private static NbtMap child(NbtMap map, String key, UnaryOperator<Object> rewrite) {
        Object value = map.get(key);
        if (value == null) return map;
        Object changed = rewrite.apply(value);
        if (changed == value) return map;
        var builder = map.toBuilder();
        builder.put(key, changed);
        return builder.build();
    }

    private static Object maps(Object value, UnaryOperator<NbtMap> rewrite) {
        if (!(value instanceof NbtList<?> list)) return value;
        List<NbtMap> changed = new ArrayList<>();
        boolean different = false;
        for (Object element : list) {
            if (!(element instanceof NbtMap map)) return value;
            NbtMap rewritten = rewrite.apply(map);
            changed.add(rewritten);
            different |= rewritten != map;
        }
        return different ? new NbtList<>(NbtType.COMPOUND, changed) : value;
    }
}
