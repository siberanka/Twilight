/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.TreeSet;

/** Walks functions in execution order with independently tracked root state. */
public final class FunctionFlow {
    private FunctionFlow() {
    }

    /** A substituted command and its source. */
    public record Step(String function, int lineNumber, String text) {
    }

    /** A display item model and its known carrier. */
    public record Mutation(String function, int lineNumber, String carrier, String model) {
    }

    /** The retained commands, mutations, and diagnostics. */
    public record Result(List<Step> steps, List<Mutation> mutations, List<String> problems) {
        public Result {
            steps = List.copyOf(steps);
            mutations = List.copyOf(mutations);
            problems = List.copyOf(problems);
        }
    }

    private static final class Display {
        final int token;
        String carrier;

        Display(int token, String carrier) {
            this.token = token;
            this.carrier = carrier;
        }
    }

    private record Context(Display executor, boolean conditional, boolean returns) {
    }

    /** Analyses each function as a separate entry point. */
    public static Result analyse(Map<String, String> functionFiles, Map<String, List<String>> functionTags) {
        return new Walker(functionFiles, functionTags).analyse();
    }

    private static final class Walker {
        final Map<String, List<FunctionLines.Line>> files = new TreeMap<>();
        final Map<String, List<String>> tags;
        final TreeSet<Step> steps = new TreeSet<>(Comparator.comparing(Step::function)
                .thenComparingInt(Step::lineNumber).thenComparing(Step::text));
        final TreeSet<Mutation> mutations = new TreeSet<>(Comparator.comparing(Mutation::function)
                .thenComparingInt(Mutation::lineNumber).thenComparing(Mutation::carrier).thenComparing(Mutation::model));
        final LinkedHashSet<String> problems = new LinkedHashSet<>();
        int work;
        int calls;
        int nextToken;
        boolean stopped;
        boolean rootStopped;
        String root;

        Walker(Map<String, String> functionFiles, Map<String, List<String>> tags) {
            this.tags = tags;
            for (String id : new TreeSet<>(functionFiles.keySet())) {
                try {
                    files.put(id, FunctionLines.read(functionFiles.get(id)));
                } catch (IllegalArgumentException exception) {
                    problem(id + ": unreadable");
                }
            }
        }

        Result analyse() {
            for (String id : files.keySet()) {
                root = id;
                calls = 0;
                rootStopped = false;
                walk(id, null, null, new TreeMap<>(), 0);
                if (stopped) {
                    break;
                }
            }
            return new Result(new ArrayList<>(steps), new ArrayList<>(mutations), new ArrayList<>(problems));
        }

        void problem(String message) {
            if (problems.size() < 1000) {
                problems.add(message);
            }
        }

        void walk(String function, Nbt.CompoundTag arguments, Display executor, TreeMap<String, Nbt> storage, int depth) {
            if (stopped || rootStopped || !files.containsKey(function)) {
                return;
            }
            if (depth > 16) {
                problem("depth " + function);
                return;
            }
            if (++calls > 8192) {
                problem("record " + root);
                rootStopped = true;
                return;
            }
            for (FunctionLines.Line line : files.get(function)) {
                if (stopped || rootStopped) {
                    return;
                }
                if (++work > 262144) {
                    problem("work");
                    stopped = true;
                    return;
                }
                String location = function + ":" + line.lineNumber();
                String text = line.text();
                if (line.macro()) {
                    if (arguments == null) {
                        // A macro function walked as its own root has no caller; only report real calls.
                        if (depth > 0) {
                            problem("ambiguous " + location + " macro without arguments");
                        }
                        continue;
                    }
                    try {
                        text = Macros.substitute(text, arguments);
                    } catch (IllegalArgumentException exception) {
                        text = null;
                    }
                    if (text == null) {
                        problem("invalid " + location + " macro");
                        continue;
                    }
                    Step step = new Step(function, line.lineNumber(), text);
                    if (steps.size() < 65536 || steps.contains(step)) {
                        steps.add(step);
                    } else {
                        problem("record steps");
                    }
                }
                Context context = context(text, executor);
                String target = FunctionLines.runTarget(text);
                if (target != null) {
                    List<FunctionLines.Token> tokens = FunctionLines.tokens(target);
                    if (tokens != null && !tokens.isEmpty()) {
                        storage(target, tokens, storage, context.conditional());
                        call(target, tokens, function, line.lineNumber(), context, storage, depth);
                        display(target, tokens, function, line.lineNumber(), context);
                        if (tokens.size() == 2 && tokens.get(0).text().equals("kill")
                                && tokens.get(1).text().equals("@s") && !context.conditional()
                                && context.executor() == executor) {
                            executor = null;
                        }
                    }
                }
                if (context.returns() && !context.conditional()) {
                    return;
                }
            }
        }

        Context context(String text, Display executor) {
            boolean conditional = false;
            boolean returns = false;
            String current = text;
            while (true) {
                List<FunctionLines.Token> tokens = FunctionLines.tokens(current);
                if (tokens == null || tokens.isEmpty()) {
                    break;
                }
                String name = tokens.get(0).text();
                if (name.equals("return")) {
                    returns = true;
                    if (tokens.size() < 2 || !tokens.get(1).text().equals("run")) {
                        break;
                    }
                    current = current.substring(tokens.get(1).end()).stripLeading();
                    continue;
                }
                if (!name.equals("execute")) {
                    break;
                }
                int i = 1;
                while (i < tokens.size() && !tokens.get(i).text().equals("run")) {
                    String sub = tokens.get(i++).text();
                    if (sub.equals("if") || sub.equals("unless") || sub.equals("store")) {
                        conditional = true;
                        while (i < tokens.size() && !List.of("run", "as", "on", "summon", "at",
                                "positioned", "rotated", "facing", "anchored", "align", "in",
                                "if", "unless", "store").contains(tokens.get(i).text())) {
                            i++;
                        }
                    } else if (sub.equals("as") || sub.equals("on") || sub.equals("summon")) {
                        if (i >= tokens.size()) {
                            conditional = true;
                            executor = null;
                            break;
                        }
                        String value = tokens.get(i++).text();
                        if (sub.equals("summon")) {
                            executor = value.equals("item_display") || value.equals("minecraft:item_display")
                                    ? new Display(nextToken++, null) : null;
                        } else if (sub.equals("on") || !value.equals("@s")) {
                            executor = null;
                        }
                    } else {
                        int count = switch (sub) {
                            case "at", "anchored", "align", "in" -> 1;
                            case "positioned", "rotated", "facing" -> 3;
                            default -> -1;
                        };
                        if (count < 0) {
                            executor = null;
                            conditional = true;
                            break;
                        }
                        if (i < tokens.size() && (tokens.get(i).text().equals("as")
                                || tokens.get(i).text().equals("over"))) {
                            count = 2;
                        } else if (sub.equals("rotated")) {
                            count = 2;
                        } else if (sub.equals("facing") && i < tokens.size()
                                && tokens.get(i).text().equals("entity")) {
                            count = 3;
                        }
                        i += count;
                    }
                }
                if (i >= tokens.size()) {
                    break;
                }
                current = current.substring(tokens.get(i).end()).stripLeading();
            }
            return new Context(executor, conditional, returns);
        }

        void storage(String text, List<FunctionLines.Token> tokens, TreeMap<String, Nbt> state, boolean conditional) {
            List<String> w = tokens.stream().map(FunctionLines.Token::text).toList();
            if (w.size() >= 5 && w.subList(0, 3).equals(List.of("data", "merge", "storage"))) {
                Nbt value = parse(text, tokens.get(4).start());
                if (value instanceof Nbt.CompoundTag compound) {
                    for (var entry : compound.values().entrySet()) {
                        if (StorageState.simplePath(entry.getKey())) {
                            write(state, w.get(3), entry.getKey(), entry.getValue(), conditional);
                        }
                    }
                }
            } else if (w.size() >= 5 && w.get(0).equals("data") && w.get(2).equals("storage")
                    && (w.get(1).equals("modify") || w.get(1).equals("remove"))
                    && StorageState.simplePath(w.get(4))) {
                Nbt value = w.size() >= 8 && w.get(1).equals("modify") && w.get(5).equals("set")
                        && w.get(6).equals("value") ? parse(text, tokens.get(7).start()) : null;
                if (value == null) {
                    forget(state, w.get(3), w.get(4));
                } else {
                    write(state, w.get(3), w.get(4), value, conditional);
                }
            }
        }

        void write(TreeMap<String, Nbt> state, String storage, String path, Nbt value, boolean conditional) {
            if (conditional) {
                forget(state, storage, path);
                return;
            }
            String key = qualify(storage) + "|" + path;
            state.keySet().removeIf(existing -> existing.startsWith(key + "."));
            state.put(key, value);
            // An older compound no longer describes a child that was overwritten.
            int dot = path.lastIndexOf('.');
            while (dot >= 0) {
                state.remove(qualify(storage) + "|" + path.substring(0, dot));
                dot = path.lastIndexOf('.', dot - 1);
            }
            state.remove(qualify(storage) + "|");
        }

        void forget(TreeMap<String, Nbt> state, String storage, String path) {
            String prefix = qualify(storage) + "|";
            String key = prefix + path;
            state.keySet().removeIf(existing -> existing.equals(key) || existing.startsWith(key + "."));
            state.remove(prefix);
            int dot = path.lastIndexOf('.');
            while (dot >= 0) {
                state.remove(prefix + path.substring(0, dot));
                dot = path.lastIndexOf('.', dot - 1);
            }
        }

        Nbt lookup(TreeMap<String, Nbt> state, String storage, String path) {
            String prefix = qualify(storage) + "|";
            Nbt exact = state.get(prefix + path);
            if (exact != null) {
                return exact;
            }
            String ancestor = path;
            while (!ancestor.isEmpty()) {
                int dot = ancestor.lastIndexOf('.');
                ancestor = dot < 0 ? "" : ancestor.substring(0, dot);
                Nbt value = state.get(prefix + ancestor);
                if (value != null) {
                    String rest = path.substring(ancestor.isEmpty() ? 0 : ancestor.length() + 1);
                    for (String segment : rest.split("\\.")) {
                        if (!(value instanceof Nbt.CompoundTag compound)) {
                            return null;
                        }
                        value = compound.values().get(segment);
                    }
                    return value;
                }
            }
            return null;
        }

        void call(String text, List<FunctionLines.Token> tokens, String function, int line, Context context,
                TreeMap<String, Nbt> state, int depth) {
            List<String> w = tokens.stream().map(FunctionLines.Token::text).toList();
            if (w.size() < 2 || !w.get(0).equals("function")) {
                return;
            }
            Nbt.CompoundTag arguments = null;
            if (w.size() >= 4 && w.get(2).equals("with")) {
                if (w.get(3).equals("entity") || w.get(3).equals("block")) {
                    problem("ambiguous " + function + ":" + line + " external arguments");
                    return;
                }
                if (!w.get(3).equals("storage") || w.size() < 5) {
                    return;
                }
                String path = w.size() >= 6 ? w.get(5) : "";
                Nbt value = path.isEmpty() || StorageState.simplePath(path) ? lookup(state, w.get(4), path) : null;
                if (!(value instanceof Nbt.CompoundTag compound)) {
                    problem("ambiguous " + function + ":" + line + " storage " + w.get(4) + " " + path);
                    return;
                }
                arguments = compound;
            } else if (w.size() >= 3) {
                Nbt value = parse(text, tokens.get(2).start());
                if (!(value instanceof Nbt.CompoundTag compound)) {
                    return;
                }
                arguments = compound;
            }
            String id = w.get(1);
            List<String> targets = id.startsWith("#") ? tags.getOrDefault(qualify(id.substring(1)), List.of())
                    : List.of(qualify(id));
            TreeMap<String, Nbt> branch = context.conditional() ? new TreeMap<>(state) : state;
            Display executor = context.executor();
            Display branchExecutor = context.conditional() && executor != null
                    ? new Display(executor.token, executor.carrier) : executor;
            for (String target : targets) {
                walk(target, arguments, branchExecutor, branch, depth + 1);
            }
            if (context.conditional()) {
                TreeSet<String> keys = new TreeSet<>(state.keySet());
                keys.addAll(branch.keySet());
                for (String key : keys) {
                    if (!Objects.equals(state.get(key), branch.get(key))) {
                        state.remove(key);
                    }
                }
                if (executor != null && !Objects.equals(executor.carrier, branchExecutor.carrier)) {
                    executor.carrier = null;
                }
            }
        }

        void display(String text, List<FunctionLines.Token> tokens, String function, int line, Context context) {
            Display display = context.executor();
            if (display == null) {
                return;
            }
            List<String> w = tokens.stream().map(FunctionLines.Token::text).toList();
            Nbt item = null;
            String model = null;
            boolean changed = false;
            if (w.size() >= 8 && w.subList(0, 5).equals(List.of("data", "modify", "entity", "@s", "item"))
                    && w.get(5).equals("set") && w.get(6).equals("value")) {
                item = parse(text, tokens.get(7).start());
                changed = true;
            } else if (w.size() >= 5 && w.subList(0, 4).equals(List.of("data", "merge", "entity", "@s"))) {
                Nbt value = parse(text, tokens.get(4).start());
                if (value instanceof Nbt.CompoundTag compound && compound.values().containsKey("item")) {
                    item = compound.values().get("item");
                    changed = true;
                }
            } else if (w.size() >= 8 && w.subList(0, 4).equals(List.of("data", "modify", "entity", "@s"))
                    && w.get(4).equals("item.components.\"minecraft:item_model\"")
                    && w.get(5).equals("set") && w.get(6).equals("value")) {
                Nbt value = parse(text, tokens.get(7).start());
                if (value instanceof Nbt.StringTag string) {
                    model = string.value();
                    if (display.carrier == null) {
                        problem("ambiguous " + function + ":" + line + " carrier");
                    }
                }
                changed = true;
            } else if (w.size() >= 7 && w.subList(0, 6).equals(List.of("item", "replace", "entity", "@s", "contents", "with"))) {
                try {
                    ItemStackParser.ItemStack stack = ItemStackParser.parse(text, tokens.get(6).start());
                    display.carrier = stack.id();
                    model = model(stack.components());
                } catch (SnbtException exception) {
                    display.carrier = null;
                }
                changed = true;
            } else if (w.size() >= 5 && w.get(0).equals("data") && w.get(2).equals("entity")
                    && w.get(3).equals("@s") && w.get(4).startsWith("item")
                    || w.size() >= 4 && w.get(0).equals("item")
                    && (w.get(1).equals("modify") || w.get(1).equals("replace"))
                    && w.get(2).equals("entity") && w.get(3).equals("@s")) {
                display.carrier = null;
                changed = true;
            }
            if (item != null || changed && w.size() >= 5 && w.get(0).equals("data")
                    && w.get(4).equals("item")) {
                display.carrier = null;
                if (item instanceof Nbt.CompoundTag compound) {
                    Nbt id = compound.values().get("id");
                    if (id instanceof Nbt.StringTag string) {
                        display.carrier = qualify(string.value());
                    }
                    Nbt components = compound.values().get("components");
                    if (components instanceof Nbt.CompoundTag componentTag) {
                        model = model(componentTag.values());
                    }
                }
            }
            if (model != null && display.carrier != null) {
                mutations.add(new Mutation(function, line, display.carrier, model));
            }
            if (changed && context.conditional()) {
                display.carrier = null;
            }
        }

        String model(Map<String, Nbt> components) {
            Nbt value = components.get("minecraft:item_model");
            if (value == null) {
                value = components.get("item_model");
            }
            return value instanceof Nbt.StringTag string ? string.value() : null;
        }

        Nbt parse(String text, int start) {
            try {
                return SnbtParser.parsePrefix(text, start).value();
            } catch (SnbtException exception) {
                return null;
            }
        }
    }

    private static String qualify(String id) {
        return id.contains(":") ? id : "minecraft:" + id;
    }
}
