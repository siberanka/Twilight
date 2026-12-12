/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Extracts and substitutes function macro arguments. */
public final class Macros {
    private Macros() {
    }

    /** Returns placeholder keys in encounter order. */
    public static List<String> keys(String line) {
        List<String> result = new ArrayList<>();
        int start = 0;
        while ((start = line.indexOf("$(", start)) >= 0) {
            int end = line.indexOf(')', start + 2);
            if (end < 0 || !line.substring(start + 2, end).matches("[A-Za-z0-9_]+")) {
                throw new IllegalArgumentException("bad macro");
            }
            result.add(line.substring(start + 2, end));
            start = end + 1;
        }
        return result;
    }

    /** Converts an argument to its macro representation. */
    public static String stringify(Nbt value) {
        return switch (value) {
            case Nbt.ByteTag n -> Byte.toString(n.value());
            case Nbt.ShortTag n -> Short.toString(n.value());
            case Nbt.IntTag n -> Integer.toString(n.value());
            case Nbt.LongTag n -> Long.toString(n.value());
            case Nbt.FloatTag n -> decimal(n.value());
            case Nbt.DoubleTag n -> decimal(n.value());
            case Nbt.StringTag n -> n.value();
            default -> SnbtWriter.write(value);
        };
    }

    private static String decimal(double value) {
        DecimalFormat format = new DecimalFormat("#", DecimalFormatSymbols.getInstance(Locale.ROOT));
        format.setMaximumFractionDigits(15);
        return format.format(value);
    }

    /** Substitutes arguments once, or returns null when one is missing. */
    public static String substitute(String line, Nbt.CompoundTag arguments) {
        List<String> names = keys(line);
        StringBuilder out = new StringBuilder();
        int position = 0;
        for (String name : names) {
            Nbt value = arguments.values().get(name);
            if (value == null) {
                return null;
            }
            int start = line.indexOf("$(", position);
            out.append(line, position, start);
            out.append(stringify(value));
            position = start + name.length() + 3;
        }
        out.append(line, position, line.length());
        return out.toString();
    }
}
