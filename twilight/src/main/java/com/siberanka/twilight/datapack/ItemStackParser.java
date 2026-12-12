/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** Parses an item id followed by optional components and legacy SNBT, accepting both forms. */
public final class ItemStackParser {
    private ItemStackParser() {
    }

    /** An item stack and its ending position. */
    public record ItemStack(String id, Map<String, Nbt> components, Set<String> removedComponents,
            Nbt.CompoundTag legacyTag, int end) {
        public ItemStack {
            components = Collections.unmodifiableMap(new LinkedHashMap<>(components));
            removedComponents = Collections.unmodifiableSet(new LinkedHashSet<>(removedComponents));
        }
    }

    /** Parses a stack starting at the given position. */
    public static ItemStack parse(String text, int start) {
        if (text == null) {
            throw new SnbtException("expected input", 0);
        }
        if (start < 0 || start > text.length()) {
            throw new SnbtException("invalid start", start);
        }
        Cursor cursor = new Cursor(text, start);
        String id = cursor.id();
        Map<String, Nbt> components = new LinkedHashMap<>();
        Set<String> removed = new LinkedHashSet<>();
        if (cursor.take('[')) {
            cursor.space();
            if (!cursor.take(']')) {
                while (true) {
                    cursor.space();
                    int entryStart = cursor.pos;
                    boolean removal = cursor.take('!');
                    int keyStart = cursor.pos;
                    String key = cursor.id();
                    if (components.containsKey(key) || removed.contains(key)) {
                        throw new SnbtException("duplicate component", keyStart);
                    }
                    if (components.size() + removed.size() == 256) {
                        throw new SnbtException("component limit exceeded", entryStart);
                    }
                    if (removal) {
                        removed.add(key);
                    } else {
                        cursor.space();
                        if (!cursor.take('=')) {
                            throw new SnbtException("expected '='", cursor.pos);
                        }
                        SnbtParser.ParseResult result = SnbtParser.parsePrefix(text, cursor.pos);
                        components.put(key, result.value());
                        cursor.pos = result.end();
                    }
                    cursor.space();
                    if (cursor.take(']')) {
                        break;
                    }
                    if (!cursor.take(',')) {
                        throw new SnbtException("expected ',' or ']'", cursor.pos);
                    }
                }
            }
        }
        Nbt.CompoundTag legacy = null;
        if (cursor.pos < text.length() && text.charAt(cursor.pos) == '{') {
            SnbtParser.ParseResult result = SnbtParser.parsePrefix(text, cursor.pos);
            if (!(result.value() instanceof Nbt.CompoundTag compound)) {
                throw new SnbtException("expected compound", cursor.pos);
            }
            legacy = compound;
            cursor.pos = result.end();
        }
        return new ItemStack(id, components, removed, legacy, cursor.pos);
    }

    private static final class Cursor {
        private final String text;
        private int pos;

        private Cursor(String text, int pos) {
            this.text = text;
            this.pos = pos;
        }

        private boolean take(char c) {
            if (pos < text.length() && text.charAt(pos) == c) {
                pos++;
                return true;
            }
            return false;
        }

        private void space() {
            while (pos < text.length() && Character.isWhitespace(text.charAt(pos))) {
                pos++;
            }
        }

        private String id() {
            int start = pos;
            while (pos < text.length() && pathChar(text.charAt(pos))) {
                pos++;
            }
            int firstEnd = pos;
            if (take(':')) {
                if (firstEnd == start) {
                    throw new SnbtException("empty namespace", start);
                }
                int slash = text.indexOf('/', start);
                if (slash >= 0 && slash < firstEnd) {
                    throw new SnbtException("invalid namespace", slash);
                }
                int pathStart = pos;
                while (pos < text.length() && pathChar(text.charAt(pos))) {
                    pos++;
                }
                if (pos == pathStart) {
                    throw new SnbtException("empty path", pos);
                }
            } else if (firstEnd == start) {
                throw new SnbtException("expected resource location", pos);
            }
            if (pos < text.length() && (Character.isUpperCase(text.charAt(pos)) || text.charAt(pos) == ':')) {
                throw new SnbtException("invalid resource location", pos);
            }
            String value = text.substring(start, pos);
            return value.indexOf(':') < 0 ? "minecraft:" + value : value;
        }

        private static boolean pathChar(char c) {
            return c >= 'a' && c <= 'z' || c >= '0' && c <= '9'
                    || c == '_' || c == '-' || c == '.' || c == '/';
        }
    }
}
