/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Scans supported resources in a datapack. */
public final class DatapackScan {
    private DatapackScan() {
    }

    /** Supplies datapack file contents. */
    public interface Source {
        List<String> paths();
        long size(String path);
        byte[] read(String path) throws IOException;
    }

    /** An item and its source. */
    public record Discovered(String origin, ItemAppearance appearance, boolean display, boolean proven) {
        public Discovered(String origin, ItemAppearance appearance) {
            this(origin, appearance, false, true);
        }
    }

    /** Returns the target of a function call using an external argument source. */
    public static String linkedFunction(String line) {
        String target = FunctionLines.runTarget(line.stripLeading().replaceFirst("^\\$", ""));
        if (target == null) return null;
        List<FunctionLines.Token> tokens = FunctionLines.tokens(target);
        if (tokens == null || tokens.size() < 5 || !tokens.get(0).text().equals("function")
                || !tokens.get(2).text().equals("with")
                || !Set.of("storage", "entity", "block").contains(tokens.get(3).text())) return null;
        String id = tokens.get(1).text();
        return id.contains(":") ? id : "minecraft:" + id;
    }

    /** Counts resources and discoveries. */
    public record Counters(int functions, int commands, int structures, int items,
            int problemsTotal, int withStorage, int withEntity, int withBlock) {
    }

    /** The immutable scan results. */
    public record Result(List<Discovered> items, List<StructureContent.BlockState> states,
            List<String> entityTypes, Counters counters, List<String> problems) {
        public Result {
            items = List.copyOf(items);
            states = List.copyOf(states);
            entityTypes = List.copyOf(entityTypes);
            problems = List.copyOf(problems);
        }
    }

    /** Scans supported files in path order. */
    public static Result scan(Source source, int dataPackFormat) {
        List<String> paths = new ArrayList<>(source.paths());
        Collections.sort(paths);
        Map<String, String> functions = new LinkedHashMap<>();
        Map<String, String> tags = new LinkedHashMap<>();
        List<Discovered> items = new ArrayList<>();
        LinkedHashSet<StructureContent.BlockState> states = new LinkedHashSet<>();
        LinkedHashSet<String> entities = new LinkedHashSet<>();
        ProblemList problems = new ProblemList();
        int withStorage = 0;
        int withEntity = 0;
        int withBlock = 0;
        int kept = 0;
        int structures = 0;
        long bytesRead = 0;
        for (String path : paths) {
            DatapackPaths.Entry entry = DatapackPaths.classify(path, dataPackFormat);
            if (entry == null || !(entry.registry().equals("function") || entry.registry().equals("tags/function")
                    || entry.registry().equals("structure"))) {
                continue;
            }
            if (++kept > 20_000) {
                problem(problems, "file limit");
                break;
            }
            boolean structure = entry.registry().equals("structure");
            if (source.size(path) > (structure ? 16L : 4L) * 1024 * 1024) {
                problem(problems, path + ": too large");
                continue;
            }
            byte[] bytes;
            try {
                bytes = source.read(path);
            } catch (IOException ex) {
                problem(problems, path + ": unreadable");
                continue;
            }
            bytesRead += bytes.length;
            if (bytesRead > 128L * 1024 * 1024) {
                problem(problems, "byte budget");
                break;
            }
            if (!structure) {
                Map<String, String> destination = entry.registry().equals("function") ? functions : tags;
                destination.put(entry.id(), new String(bytes, StandardCharsets.UTF_8));
                continue;
            }
            structures++;
            try {
                StructureContent.Result content = StructureContent.read(BinaryNbt.read(bytes, BinaryNbt.STRUCTURE, Set.of("pos", "blockPos")).value());
                for (NbtItems.Found found : content.items()) {
                    String pathName = found.path();
                    boolean display = pathName.substring(pathName.lastIndexOf('.') + 1).equals("item")
                            && !pathName.contains("components");
                    items.add(new Discovered("structure " + entry.id() + " " + pathName, ItemAppearance.of(found.item()), display, true));
                }
                states.addAll(content.states());
                entities.addAll(content.entityTypes());
                for (String message : content.problems()) {
                    problem(problems, entry.id() + ": " + message);
                }
            } catch (IOException ex) {
                String message = ex.getMessage();
                problem(problems, entry.id() + ": " + (message != null && message.startsWith("nbt too") ? message : "bad nbt"));
            }
        }
        FunctionTags.Result resolved = FunctionTags.resolve(tags, functions.keySet());
        FunctionGraph.Result graph = FunctionGraph.analyse(functions, resolved.tags());
        FunctionFlow.Result flow = FunctionFlow.analyse(functions, resolved.tags());
        Set<String> provenSteps = new LinkedHashSet<>();
        for (FunctionFlow.Step step : flow.steps()) {
            provenSteps.add(step.function() + "\n" + step.lineNumber() + "\n" + step.text());
        }
        for (String message : resolved.problems()) {
            problem(problems, message);
        }
        for (String message : graph.problems()) {
            problem(problems, message);
        }
        for (String message : flow.problems()) {
            problem(problems, "flow " + message);
        }
        for (FunctionFlow.Mutation mutation : flow.mutations()) {
            ItemStackParser.ItemStack stack = new ItemStackParser.ItemStack(mutation.carrier(),
                    Map.of("minecraft:item_model", new Nbt.StringTag(mutation.model())), Set.of(), null, 0);
            items.add(new Discovered("function " + mutation.function() + ":" + mutation.lineNumber() + " item",
                    ItemAppearance.of(stack), true, true));
        }
        for (FunctionGraph.Command command : graph.commands()) {
            String origin = "function " + command.function() + ":" + command.lineNumber();
            boolean proven = !command.storageDerived() || provenSteps.contains(command.function() + "\n"
                    + command.lineNumber() + "\n" + command.text());
            for (String message : CommandScanner.problems(command.text())) {
                problem(problems, origin + ": " + message);
            }
            for (CommandScanner.Reference reference : CommandScanner.scan(command.text())) {
                if (reference.kind() == CommandScanner.Kind.ITEM) {
                    items.add(new Discovered(origin, ItemAppearance.of(reference.item()), false, proven));
                }
            }
            String target = FunctionLines.runTarget(command.text());
            if (target == null) {
                continue;
            }
            List<FunctionLines.Token> tokens = FunctionLines.tokens(target);
            if (tokens != null && tokens.size() >= 4 && tokens.get(0).text().equals("function")
                    && tokens.get(2).text().equals("with")) {
                switch (tokens.get(3).text()) {
                    case "storage" -> withStorage++;
                    case "entity" -> withEntity++;
                    case "block" -> withBlock++;
                    default -> { }
                }
            }
            if (tokens == null || tokens.isEmpty()
                    || !List.of("summon", "setblock", "fill", "data").contains(tokens.get(0).text())) {
                continue;
            }
            for (FunctionLines.Token token : tokens) {
                int index = token.text().indexOf('{');
                if (index < 0) {
                    continue;
                }
                try {
                    Nbt value = SnbtParser.parsePrefix(target, token.start() + index).value();
                    if (value instanceof Nbt.CompoundTag compound) {
                        for (String message : NbtItems.problems(compound)) {
                            problem(problems, origin + ": " + message);
                        }
                        for (NbtItems.Found found : NbtItems.find(compound)) {
                            boolean display = tokens.size() >= 2 && tokens.get(0).text().equals("summon")
                                    && List.of("item_display", "minecraft:item_display").contains(tokens.get(1).text())
                                    && found.path().equals("item");
                            items.add(new Discovered(origin + " " + found.path(), ItemAppearance.of(found.item()),
                                    display, proven));
                        }
                    }
                } catch (SnbtException ex) {
                    // Invalid command SNBT is handled by the command scanner.
                }
            }
        }
        return new Result(items, new ArrayList<>(states), new ArrayList<>(entities),
                new Counters(functions.size(), graph.commands().size(), structures, items.size(),
                        problems.total, withStorage, withEntity, withBlock), problems);
    }

    private static final class ProblemList extends ArrayList<String> {
        int total;
    }

    private static void problem(ProblemList problems, String message) {
        problems.total++;
        if (problems.size() < 1000) {
            problems.add(message);
        } else if (problems.size() == 1000) {
            problems.add("more problems omitted");
        }
    }
}
