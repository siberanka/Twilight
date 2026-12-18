/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.text;

import java.util.LinkedHashMap;
import java.util.Map;

/** Bounded session mappings between original and substituted item text. */
public final class ItemTextMap {
    private static final int LIMIT = 4096;
    private final Map<String, String> pairs = new LinkedHashMap<>();

    /** Records a pair; conflicting values make the original text ambiguous. */
    public synchronized void record(String plain, String aliased) {
        if (plain == null || aliased == null || plain.equals(aliased)) return;
        if (pairs.containsKey(plain)) {
            if (!aliased.equals(pairs.get(plain))) pairs.put(plain, null);
            return;
        }
        if (pairs.size() == LIMIT) pairs.remove(pairs.keySet().iterator().next());
        pairs.put(plain, aliased);
    }

    /** Returns the substituted text, or null for unknown or ambiguous text. */
    public synchronized String aliased(String plain) {
        return pairs.get(plain);
    }

    /** Reverses exact text first, then known unambiguous character substitutions. */
    public synchronized String plain(String text) {
        if (text == null) return null;
        Map<Integer, Integer> characters = new LinkedHashMap<>();
        String exact = null;
        boolean exactAmbiguous = false;
        for (var entry : pairs.entrySet()) {
            String alias = entry.getValue();
            if (alias == null) continue;
            if (alias.equals(text)) {
                if (exact != null && !exact.equals(entry.getKey())) exactAmbiguous = true;
                exact = entry.getKey();
            }
            int[] source = entry.getKey().codePoints().toArray();
            int[] target = alias.codePoints().toArray();
            if (source.length != target.length) continue;
            for (int i = 0; i < source.length; i++) {
                if (source[i] == target[i]) continue;
                if (characters.containsKey(target[i]) && !java.util.Objects.equals(characters.get(target[i]), source[i])) {
                    characters.put(target[i], null);
                } else if (!characters.containsKey(target[i])) {
                    characters.put(target[i], source[i]);
                }
            }
        }
        if (exact != null && !exactAmbiguous) return exact;
        StringBuilder result = new StringBuilder();
        boolean changed = false;
        for (int offset = 0; offset < text.length();) {
            int codePoint = text.codePointAt(offset);
            Integer original = characters.get(codePoint);
            result.appendCodePoint(original == null ? codePoint : original);
            changed |= original != null && original != codePoint;
            offset += Character.charCount(codePoint);
        }
        return changed ? result.toString() : text;
    }

    /** Removes all recorded mappings. */
    public synchronized void clear() {
        pairs.clear();
    }
}
