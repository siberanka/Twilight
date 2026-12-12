/* Copyright (c) 2026 siberanka. Twilight License, see LICENSE. */
package com.siberanka.twilight.source;

import java.util.*;
import java.util.regex.Pattern;

/** Resolve a bounded, literal model argument forwarded through datapack function macros to a display item. */
final class MacroDisplayDiscovery {
    private static final int MAX_RECORDS = 8192;
    private static final int MAX_WORK = 262_144;
    private static final int MAX_DEPTH = 16;
    private static final Pattern CALL = Pattern.compile("\\bfunction\\s+([a-z0-9_.-]+:[a-z0-9_./-]+)\\s+\\{");
    private static final Pattern MODEL = Pattern.compile("(?:^|[,{\\s])[\"']?model[\"']?\\s*:\\s*[\"']?([a-z0-9_.-]+:[a-z0-9_./-]+)");
    private static final Pattern FORWARD = Pattern.compile("(?:^|[,{\\s])[\"']?model[\"']?\\s*:\\s*[\"']?\\$\\(model\\)");
    private static final Pattern CARRIER = Pattern.compile("\\bitem\\s*:\\s*\\{\\s*[\"']?id[\"']?\\s*:\\s*[\"']?((?:minecraft:)?[a-z0-9_]+)[\"']?\\s*,\\s*(?:[\"']?count[\"']?\\s*:\\s*\\d+[bBsS]?\\s*,\\s*)?[\"']?components[\"']?\\s*:\\s*\\{\\s*[\"']?(?:minecraft:)?item_model[\"']?\\s*:\\s*[\"']?\\$\\(model\\)");
    private static final Pattern SUMMON_CONTEXT = Pattern.compile("\\bsummon\\s+(?:minecraft:)?item_display\\s+run\\s*$");

    record Mapping(String base, String model, String source) {}
    private record Target(String function, boolean display) {}
    private record Edge(String function, boolean summonsDisplay, boolean preservesExecutor) {}
    private record Invocation(Target target, String model, String source) {}

    private final Map<String, Set<Edge>> forward = new HashMap<>();
    private final Map<String, Set<String>> direct = new HashMap<>(), merge = new HashMap<>();
    private final Set<Invocation> calls = new LinkedHashSet<>();
    private int records;
    private int work;
    private boolean limited;

    void accept(String path, String line) {
        if (!line.contains("model") || line.stripLeading().startsWith("#")) return;
        String[] parts = path.split("/", 4);
        if (parts.length != 4 || !Set.of("function", "functions").contains(parts[2])
                || !parts[3].endsWith(".mcfunction")) return;
        String function = parts[1] + ":" + parts[3].substring(0, parts[3].length() - 11);
        if (!validId(function)) return;
        var carrier = CARRIER.matcher(line);
        Map<String, Set<String>> carriers = line.contains("summon ") && line.contains("item_display")
                ? direct : line.contains("data merge entity @s") ? merge : null;
        if (carriers != null) {
            while (carrier.find() && reserve()) {
                String value = carrier.group(1);
                if (value.length() <= 256)
                    carriers.computeIfAbsent(function, ignored -> new TreeSet<>()).add(qualified(value));
            }
        }
        var call = CALL.matcher(line);
        if (!call.find()) return;
        String target = call.group(1);
        if (!validId(target)) return;
        String prefix = line.substring(0, call.start()).strip();
        boolean summonsDisplay = SUMMON_CONTEXT.matcher(prefix).find();
        boolean preservesExecutor = prefix.isEmpty() || prefix.equals("$");
        String arguments = line.substring(call.end() - 1);
        if (FORWARD.matcher(arguments).find() && reserve()) {
            forward.computeIfAbsent(function, ignored -> new LinkedHashSet<>())
                    .add(new Edge(target, summonsDisplay, preservesExecutor));
        }
        var literal = MODEL.matcher(arguments);
        while (literal.find() && reserve()) {
            String model = literal.group(1);
            if (validId(model)) calls.add(new Invocation(new Target(target, summonsDisplay), model, path));
        }
    }

    Set<Mapping> finish() {
        Set<Mapping> result = new LinkedHashSet<>();
        Map<Target, Set<String>> memo = new HashMap<>();
        for (Invocation call : calls) {
            Set<String> bases = memo.computeIfAbsent(call.target(), this::resolve);
            for (String base : bases) {
                result.add(new Mapping(base, call.model(), call.source()));
                if (result.size() >= MAX_RECORDS) {
                    limited = true;
                    return result;
                }
            }
            if (work == MAX_WORK) break;
        }
        return result;
    }

    private Set<String> resolve(Target start) {
        Set<Target> visited = new HashSet<>();
        Set<String> bases = new TreeSet<>();
        var level = new ArrayList<Target>();
        level.add(start);
        visited.add(start);
        for (int depth = 0; depth <= MAX_DEPTH && !level.isEmpty(); depth++) {
            var next = new ArrayList<Target>();
            for (Target current : level) {
                if (!step()) return bases;
                if (!addBases(bases, direct.getOrDefault(current.function(), Set.of()))) return bases;
                if (current.display() && !addBases(bases, merge.getOrDefault(current.function(), Set.of()))) return bases;
                if (depth == MAX_DEPTH) {
                    if (forward.containsKey(current.function())) limited = true;
                    continue;
                }
                for (Edge edge : forward.getOrDefault(current.function(), Set.of())) {
                    if (!step()) return bases;
                    var target = new Target(edge.function(),
                            edge.summonsDisplay() || (edge.preservesExecutor() && current.display()));
                    if (visited.add(target)) next.add(target);
                }
            }
            level = next;
        }
        return bases;
    }

    private boolean addBases(Set<String> result, Set<String> carriers) {
        for (String carrier : carriers) {
            if (!step()) return false;
            result.add(carrier);
        }
        return true;
    }

    boolean limited() {
        return limited;
    }

    private boolean reserve() {
        if (records < MAX_RECORDS) {
            records++;
            return true;
        }
        limited = true;
        return false;
    }

    private boolean step() {
        if (work < MAX_WORK) {
            work++;
            return true;
        }
        limited = true;
        return false;
    }

    private static boolean validId(String id) {
        return id.length() <= 256 && !id.contains("..");
    }

    private static String qualified(String value) {
        return value.contains(":") ? value : "minecraft:" + value;
    }
}
