/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import java.util.Map;

/** Writes NBT values as SNBT. */
public final class SnbtWriter {
    private SnbtWriter() {
    }

    /** Writes one value. */
    public static String write(Nbt value) {
        StringBuilder out = new StringBuilder();
        append(out, value, 0);
        return out.toString();
    }

    private static void quote(StringBuilder out, String value) {
        char quote = value.indexOf('"') >= 0 && value.indexOf('\'') < 0 ? '\'' : '"';
        out.append(quote);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\\' || c == quote) {
                out.append('\\');
            }
            out.append(c);
        }
        out.append(quote);
    }

    private static void append(StringBuilder out, Nbt value, int depth) {
        if (value instanceof Nbt.ListTag || value instanceof Nbt.CompoundTag) {
            if (depth >= 512) {
                throw new IllegalArgumentException("nesting limit exceeded");
            }
            depth++;
        }
        switch (value) {
            case Nbt.ByteTag n -> out.append(n.value()).append('b');
            case Nbt.ShortTag n -> out.append(n.value()).append('s');
            case Nbt.IntTag n -> out.append(n.value());
            case Nbt.LongTag n -> out.append(n.value()).append('L');
            case Nbt.FloatTag n -> {
                if (!Float.isFinite(n.value())) {
                    throw new IllegalArgumentException("non-finite float");
                }
                out.append(Float.toString(n.value())).append('f');
            }
            case Nbt.DoubleTag n -> {
                if (!Double.isFinite(n.value())) {
                    throw new IllegalArgumentException("non-finite double");
                }
                out.append(Double.toString(n.value())).append('d');
            }
            case Nbt.StringTag n -> quote(out, n.value());
            case Nbt.ByteArrayTag n -> {
                out.append("[B;");
                for (int i = 0; i < n.values().length; i++) {
                    if (i > 0) {
                        out.append(',');
                    }
                    out.append(n.values()[i]).append('b');
                }
                out.append(']');
            }
            case Nbt.IntArrayTag n -> {
                out.append("[I;");
                for (int i = 0; i < n.values().length; i++) {
                    if (i > 0) {
                        out.append(',');
                    }
                    out.append(n.values()[i]);
                }
                out.append(']');
            }
            case Nbt.LongArrayTag n -> {
                out.append("[L;");
                for (int i = 0; i < n.values().length; i++) {
                    if (i > 0) {
                        out.append(',');
                    }
                    out.append(n.values()[i]).append('L');
                }
                out.append(']');
            }
            case Nbt.ListTag n -> {
                out.append('[');
                boolean first = true;
                for (Nbt item : n.values()) {
                    if (!first) {
                        out.append(',');
                    }
                    first = false;
                    append(out, item, depth);
                }
                out.append(']');
            }
            case Nbt.CompoundTag n -> {
                out.append('{');
                boolean first = true;
                for (Map.Entry<String, Nbt> entry : n.values().entrySet()) {
                    if (!first) {
                        out.append(',');
                    }
                    first = false;
                    if (entry.getKey().matches("[A-Za-z0-9._+-]+")) {
                        out.append(entry.getKey());
                    } else {
                        quote(out, entry.getKey());
                    }
                    out.append(':');
                    append(out, entry.getValue(), depth);
                }
                out.append('}');
            }
        }
    }
}
