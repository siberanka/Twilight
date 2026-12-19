/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the positioning metadata used by HUD text shaders. */
final class HudShader {
    record Anchor(int id, double xPercent, double yPercent, double layer, double opacity, int property) {}
    record Decoded(int id, int ascent) {}

    private static final String NUMBER = "[+-]?(?:\\d+(?:\\.\\d*)?|\\.\\d+)(?:[eE][+-]?\\d+)?";
    private static final Pattern BIT = Pattern.compile("\\bbit\\s*=\\s*int\\s*\\(\\s*pos\\s*\\.\\s*y\\s*\\)\\s*>>\\s*HEIGHT_BIT\\b");
    private static final Pattern FLAG = Pattern.compile("\\(\\s*bit\\s*>>\\s*MAX_BIT\\s*\\)\\s*&\\s*1\\b");
    private static final Pattern CASE = Pattern.compile("\\bcase\\s+(\\d+)\\s*:");
    private static final Pattern BREAK = Pattern.compile("\\bbreak\\s*;");
    private final int heightBit;
    private final int maxBit;
    private final int addOffset;
    private final int defaultOffset;
    private final Map<Integer, Anchor> anchors;

    private HudShader(int heightBit, int maxBit, int addOffset, int defaultOffset, Map<Integer, Anchor> anchors) {
        this.heightBit = heightBit;
        this.maxBit = maxBit;
        this.addOffset = addOffset;
        this.defaultOffset = defaultOffset;
        this.anchors = Map.copyOf(anchors);
    }

    static HudShader parse(String vsh) {
        if (vsh == null || vsh.length() > 65536 || vsh.getBytes(StandardCharsets.UTF_8).length > 65536
                || !BIT.matcher(vsh).find() || !FLAG.matcher(vsh).find()) {
            return null;
        }
        try {
            int heightBit = define(vsh, "HEIGHT_BIT");
            int maxBit = define(vsh, "MAX_BIT");
            int addOffset = define(vsh, "ADD_OFFSET");
            int defaultOffset = define(vsh, "DEFAULT_OFFSET");
            if (heightBit < 0 || heightBit > 30 || maxBit < 0 || maxBit > 30) {
                return null;
            }
            Map<Integer, Anchor> anchors = new LinkedHashMap<>();
            Matcher cases = CASE.matcher(vsh);
            int count = 0;
            while (cases.find()) {
                if (++count > 4096) {
                    return null;
                }
                int id = Integer.parseInt(cases.group(1));
                Matcher end = BREAK.matcher(vsh);
                if (!end.find(cases.end())) {
                    return null;
                }
                String body = vsh.substring(cases.end(), end.start());
                if (CASE.matcher(body).find()) {
                    return null;
                }
                anchors.put(id, new Anchor(id, percent(body, "x"), percent(body, "y"),
                        number(body, "layer", 0), number(body, "opacity", 1), integer(body, "property", 0)));
            }
            return new HudShader(heightBit, maxBit, addOffset, defaultOffset, anchors);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static int define(String source, String name) {
        Matcher matcher = Pattern.compile("#\\s*define\\s+" + name + "\\s+([+-]?\\d+)(?![\\w.])").matcher(source);
        if (!matcher.find()) {
            throw new IllegalArgumentException("Missing integer define");
        }
        return Integer.parseInt(matcher.group(1));
    }

    private static double percent(String body, String axis) {
        Matcher matcher = Pattern.compile("\\b" + axis + "Gui\\s*=\\s*ui\\s*\\.\\s*" + axis
                + "\\s*\\*\\s*(" + NUMBER + ")\\s*/\\s*(" + NUMBER + ")\\s*;").matcher(body);
        if (!matcher.find()) {
            return 0;
        }
        double value = Double.parseDouble(matcher.group(1)) / Double.parseDouble(matcher.group(2)) * 100;
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException("Invalid percentage");
        }
        return value;
    }

    private static double number(String body, String name, double fallback) {
        Matcher matcher = Pattern.compile("\\b" + name + "\\s*=\\s*(" + NUMBER + ")\\s*;").matcher(body);
        if (!matcher.find()) {
            return fallback;
        }
        double value = Double.parseDouble(matcher.group(1));
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException("Invalid number");
        }
        return value;
    }

    private static int integer(String body, String name, int fallback) {
        Matcher matcher = Pattern.compile("\\b" + name + "\\s*=\\s*([+-]?\\d+)\\s*;").matcher(body);
        return matcher.find() ? Integer.parseInt(matcher.group(1)) : fallback;
    }

    int heightBit() { return heightBit; }
    int maxBit() { return maxBit; }
    int addOffset() { return addOffset; }
    int defaultOffset() { return defaultOffset; }
    Map<Integer, Anchor> anchors() { return anchors; }

    Decoded decode(int ascent) {
        long y = -(long) ascent;
        if (y < (1L << heightBit)) {
            return null;
        }
        long bit = y >> heightBit;
        if (((bit >> maxBit) & 1) != 1) {
            return null;
        }
        long id = bit - (1L << maxBit);
        long realAscent = -(y - (bit << heightBit) - addOffset - defaultOffset);
        if (id > Integer.MAX_VALUE || realAscent < Integer.MIN_VALUE || realAscent > Integer.MAX_VALUE) {
            return null;
        }
        return new Decoded((int) id, (int) realAscent);
    }

    static String find(Function<String, String> reader) {
        return reader.apply("assets/minecraft/shaders/core/rendertype_text.vsh");
    }
}
