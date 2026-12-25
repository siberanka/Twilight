/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.menu;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class SourceSettings {
    public record Provider(String key, String plugin) {}

    public static final List<Provider> PROVIDERS = List.of(
            new Provider("itemsadder", "ItemsAdder"), new Provider("nexo", "Nexo"),
            new Provider("craftengine", "CraftEngine"), new Provider("oraxen", "Oraxen"),
            new Provider("bettermodel", "BetterModel"), new Provider("modelengine", "ModelEngine"),
            new Provider("customnameplates", "CustomNameplates"), new Provider("betterhud", "BetterHud"),
            new Provider("realisticseasons", "RealisticSeasons"), new Provider("magic", "Magic"));
    public static final List<String> MODES = List.of("auto", "generated", "contents", "off");

    private static final Pattern ENTRY = Pattern.compile("^( *)([A-Za-z0-9-]+):(.*)$");

    private SourceSettings() {}

    public static String normalize(Object value) {
        if (value == null) {
            return "auto";
        }
        String mode = String.valueOf(value).trim().toLowerCase(Locale.ROOT);
        mode = switch (mode) {
            case "true" -> "auto";
            case "false", "none" -> "off";
            default -> mode;
        };
        return MODES.contains(mode) ? mode : "auto";
    }

    public static String next(String mode) {
        return MODES.get((MODES.indexOf(normalize(mode)) + 1) % MODES.size());
    }

    public static String providerMode(String yaml, String key) {
        Document doc = new Document(yaml);
        int providers = doc.providers();
        if (providers < 0) {
            return "auto";
        }
        int index = doc.entry(providers + 1, doc.childrenEnd(providers, 2), key, -1);
        return index < 0 ? "auto" : normalize(value(doc.lines.get(index)));
    }

    public static boolean datapacks(String yaml) {
        Document doc = new Document(yaml);
        int sources = doc.sources();
        if (sources < 0) {
            return true;
        }
        int index = doc.entry(sources + 1, doc.sectionEnd(sources), "datapacks", 2);
        if (index < 0) {
            return true;
        }
        String value = value(doc.lines.get(index)).trim();
        return !value.equalsIgnoreCase("false") && !value.equalsIgnoreCase("off");
    }

    public static String withProvider(String yaml, String key, String mode) {
        if (key == null || !key.matches("[a-z0-9]+") || mode == null || !MODES.contains(mode)) {
            throw new IllegalArgumentException("Invalid provider or mode");
        }
        Document doc = new Document(yaml);
        int sources = doc.sources();
        if (sources < 0) {
            doc.appendSources(List.of("  providers:", "    " + key + ": " + mode));
            return doc.result();
        }
        int providers = doc.providers();
        if (providers < 0) {
            int inline = doc.inlineProviders();
            if (inline >= 0) {
                String line = doc.lines.get(inline);
                int comment = line.indexOf(" #");
                doc.lines.set(inline, "  providers:" + (comment < 0 ? "" : line.substring(comment)));
                doc.lines.add(inline + 1, "    " + key + ": " + mode);
            } else {
                doc.lines.add(sources + 1, "  providers:");
                doc.lines.add(sources + 2, "    " + key + ": " + mode);
            }
            return doc.result();
        }
        int end = doc.childrenEnd(providers, 2);
        int index = doc.entry(providers + 1, end, key, -1);
        if (index >= 0) {
            doc.lines.set(index, replaceValue(doc.lines.get(index), mode));
        } else {
            int last = doc.lastContent(providers + 1, end);
            String indent = last < 0 ? "    " : doc.lines.get(last).substring(0, indentation(doc.lines.get(last)));
            doc.lines.add(last < 0 ? providers + 1 : last + 1, indent + key + ": " + mode);
        }
        return doc.result();
    }

    public static String withDatapacks(String yaml, boolean enabled) {
        Document doc = new Document(yaml);
        int sources = doc.sources();
        String replacement = Boolean.toString(enabled);
        if (sources < 0) {
            doc.appendSources(List.of("  datapacks: " + replacement));
            return doc.result();
        }
        int end = doc.sectionEnd(sources);
        int index = doc.entry(sources + 1, end, "datapacks", 2);
        if (index >= 0) {
            doc.lines.set(index, replaceValue(doc.lines.get(index), replacement));
        } else {
            int last = doc.lastContent(sources + 1, end);
            doc.lines.add(last < 0 ? sources + 1 : last + 1, "  datapacks: " + replacement);
        }
        return doc.result();
    }

    private static String value(String line) {
        String tail = line.substring(line.indexOf(':') + 1);
        int comment = tail.indexOf(" #");
        return comment < 0 ? tail : tail.substring(0, comment);
    }

    private static String replaceValue(String line, String replacement) {
        int colon = line.indexOf(':');
        int start = colon + 1;
        while (start < line.length() && line.charAt(start) == ' ') {
            start++;
        }
        int comment = line.indexOf(" #", start);
        String prefix = line.substring(0, start);
        if (start == colon + 1) {
            prefix += " ";
        }
        return prefix + replacement + (comment < 0 ? "" : line.substring(comment));
    }

    private static int indentation(String line) {
        int i = 0;
        while (i < line.length() && line.charAt(i) == ' ') {
            i++;
        }
        return i;
    }

    private static boolean ignored(String line) {
        return line.isBlank() || line.stripLeading().startsWith("#");
    }

    private static final class Document {
        private final String ending;
        private final boolean finalEnding;
        private final List<String> lines;

        private Document(String yaml) {
            ending = yaml.contains("\r\n") ? "\r\n" : "\n";
            finalEnding = yaml.endsWith("\n");
            lines = new ArrayList<>(Arrays.asList(yaml.split("\\r?\\n", -1)));
            if (finalEnding) {
                lines.remove(lines.size() - 1);
            }
        }

        private int sources() {
            for (int i = 0; i < lines.size(); i++) {
                if (lines.get(i).matches("sources:[ ]*(?:#.*)?")) {
                    return i;
                }
            }
            return -1;
        }

        private int sectionEnd(int start) {
            return childrenEnd(start, 0);
        }

        private int childrenEnd(int start, int indent) {
            int i = start + 1;
            while (i < lines.size() && (ignored(lines.get(i)) || indentation(lines.get(i)) > indent)) {
                i++;
            }
            return i;
        }

        private int providers() {
            int source = sources();
            if (source < 0) {
                return -1;
            }
            for (int i = source + 1; i < sectionEnd(source); i++) {
                if (lines.get(i).matches("  providers:[ ]*(?:#.*)?")) {
                    return i;
                }
            }
            return -1;
        }

        private int inlineProviders() {
            int source = sources();
            for (int i = source + 1; i < sectionEnd(source); i++) {
                if (lines.get(i).matches("  providers:[ ]*(?:\\{\\}|\\[\\])[ ]*(?:#.*)?")) {
                    return i;
                }
            }
            return -1;
        }

        private int entry(int start, int end, String key, int indent) {
            for (int i = start; i < end; i++) {
                Matcher matcher = ENTRY.matcher(lines.get(i));
                if (matcher.matches() && (indent < 0 || matcher.group(1).length() == indent)
                        && matcher.group(2).toLowerCase(Locale.ROOT).replace("-", "").equals(key)) {
                    return i;
                }
            }
            return -1;
        }

        private int lastContent(int start, int end) {
            for (int i = end - 1; i >= start; i--) {
                if (!ignored(lines.get(i))) {
                    return i;
                }
            }
            return -1;
        }

        private void appendSources(List<String> children) {
            if (lines.size() == 1 && lines.get(0).isEmpty()) {
                lines.clear();
            } else if (!lines.isEmpty() && !lines.get(lines.size() - 1).isBlank()) {
                lines.add("");
            }
            lines.add("sources:");
            lines.addAll(children);
        }

        private String result() {
            return String.join(ending, lines) + (finalEnding ? ending : "");
        }
    }
}
