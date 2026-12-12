/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Expands statically known function macro calls. */
public final class FunctionGraph {
    private FunctionGraph() {
    }

    /** A concrete command and its source. */
    public record Command(String function, int lineNumber, String text, Nbt.CompoundTag arguments, boolean storageDerived) {
        public Command(String function, int lineNumber, String text, Nbt.CompoundTag arguments) {
            this(function, lineNumber, text, arguments, false);
        }
    }

    /** Commands and diagnostics produced by the analysis. */
    public record Result(List<Command> commands, List<String> problems) {
        public Result {
            commands = List.copyOf(commands);
            problems = List.copyOf(problems);
        }
    }

    private record Pending(String function, Nbt.CompoundTag arguments, boolean storageDerived) {
    }

    private record StorageCall(String function, String storage, String path) {
    }

    /** Analyses function files and resolved function tags. */
    public static Result analyse(Map<String, String> functionFiles, Map<String, List<String>> functionTags) {
        Map<String, List<FunctionLines.Line>> files = new TreeMap<>();
        List<String> problems = new ArrayList<>();
        for (String id : new java.util.TreeSet<>(functionFiles.keySet())) {
            try {
                files.put(id, FunctionLines.read(functionFiles.get(id)));
            } catch (IllegalArgumentException exception) {
                problems.add(id + ": unreadable");
            }
        }
        Map<String, Set<Nbt.CompoundTag>> known = new HashMap<>();
        Set<String> limited = new HashSet<>();
        Set<String> bad = new HashSet<>();
        ArrayDeque<Pending> queue = new ArrayDeque<>();
        Set<Pending> seen = new HashSet<>();
        List<Command> commands = new ArrayList<>();
        StorageState storage = new StorageState();
        Set<StorageCall> calls = new LinkedHashSet<>();
        for (String id : files.keySet()) {
            known.put(id, new LinkedHashSet<>());
            for (FunctionLines.Line line : files.get(id)) {
                if (line.macro()) {
                    try {
                        Macros.keys(line.text());
                    } catch (IllegalArgumentException exception) {
                        String location = id + ":" + line.lineNumber();
                        bad.add(location);
                        problems.add(location + ": bad macro");
                    }
                }
            }
        }
        boolean stopped = false;
        outer: for (String id : files.keySet()) {
            for (FunctionLines.Line line : files.get(id)) {
                if (!line.macro()) {
                    if (commands.size() == 200_000) {
                        problems.add("command limit");
                        stopped = true;
                        break outer;
                    }
                    Command command = new Command(id, line.lineNumber(), line.text(), null);
                    commands.add(command);
                    scan(command, functionTags, known, limited, queue, seen, problems);
                    scanStorage(command, functionTags, storage, calls);
                }
            }
        }
        int rounds = 0;
        while (!stopped) {
          while (!stopped && !queue.isEmpty()) {
            Pending pending = queue.remove();
            for (FunctionLines.Line line : files.get(pending.function())) {
                String location = pending.function() + ":" + line.lineNumber();
                if (!line.macro() || bad.contains(location)) {
                    continue;
                }
                String text = Macros.substitute(line.text(), pending.arguments());
                if (text == null) {
                    problems.add(location + ": missing macro key");
                    continue;
                }
                if (commands.size() == 200_000) {
                    problems.add("command limit");
                    stopped = true;
                    break;
                }
                Command command = new Command(pending.function(), line.lineNumber(), text, pending.arguments(), pending.storageDerived());
                commands.add(command);
                scan(command, functionTags, known, limited, queue, seen, problems);
                scanStorage(command, functionTags, storage, calls);
            }
          }
          if (stopped) {
              break;
          }
          boolean added = false;
          for (StorageCall call : calls) {
              List<FunctionLines.Line> lines = files.get(call.function());
              if (lines == null) {
                  continue;
              }
              Set<String> keys = new LinkedHashSet<>();
              for (FunctionLines.Line line : lines) {
                  if (line.macro()) {
                      try {
                          keys.addAll(Macros.keys(line.text()));
                      } catch (IllegalArgumentException ignored) {
                          // Invalid macro lines were already reported.
                      }
                  }
              }
              for (Nbt.CompoundTag args : storage.arguments(call.storage(), call.path(), List.copyOf(keys))) {
                  Set<Nbt.CompoundTag> sets = known.get(call.function());
                  Pending next = new Pending(call.function(), args, true);
                  if (seen.contains(next)) {
                      continue;
                  }
                  if (!sets.contains(args) && sets.size() == 64) {
                      if (limited.add(call.function())) {
                          problems.add(call.function() + ": argument limit");
                      }
                  } else {
                      sets.add(args);
                      seen.add(next);
                      queue.add(next);
                      added = true;
                  }
              }
          }
          if (!added) {
              break;
          }
          if (++rounds > 64) {
              problems.add("storage rounds limit");
              break;
          }
        }
        for (String id : files.keySet()) {
            if (known.get(id).isEmpty() && files.get(id).stream().anyMatch(FunctionLines.Line::macro)) {
                problems.add(id + ": dynamic macro");
            }
        }
        return new Result(commands, problems);
    }

    private static void scanStorage(Command command, Map<String, List<String>> tags,
            StorageState storage, Set<StorageCall> calls) {
        String target = FunctionLines.runTarget(command.text());
        if (target == null) {
            return;
        }
        List<FunctionLines.Token> tokens = FunctionLines.tokens(target);
        if (tokens == null || tokens.isEmpty()) {
            return;
        }
        List<String> words = tokens.stream().map(FunctionLines.Token::text).toList();
        if ((words.size() == 5 || words.size() == 6) && words.get(0).equals("function")
                && words.get(2).equals("with") && words.get(3).equals("storage")) {
            String path = words.size() == 6 ? words.get(5) : "";
            if (path.isEmpty() || StorageState.simplePath(path)) {
                String id = words.get(1);
                List<String> targets = id.startsWith("#") ? tags.getOrDefault(qualify(id.substring(1)), List.of())
                        : List.of(qualify(id));
                for (String function : targets) {
                    calls.add(new StorageCall(function, words.get(4), path));
                }
            }
        }
        int valueIndex = -1;
        String path = "";
        boolean compound = false;
        if (words.size() >= 5 && words.subList(0, 3).equals(List.of("data", "merge", "storage"))) {
            valueIndex = 4;
            compound = true;
        } else if (words.size() >= 8 && words.subList(0, 3).equals(List.of("data", "modify", "storage"))
                && StorageState.simplePath(words.get(4)) && words.get(6).equals("value")
                && (words.get(5).equals("set") || words.get(5).equals("merge"))) {
            path = words.get(4);
            compound = words.get(5).equals("merge");
            valueIndex = 7;
        }
        if (valueIndex >= 0) {
            try {
                Nbt value = SnbtParser.parsePrefix(target, tokens.get(valueIndex).start()).value();
                if (!compound || value instanceof Nbt.CompoundTag) {
                    storage.write(words.get(3), path, value);
                }
            } catch (SnbtException ignored) {
                // Invalid literal writes cannot supply arguments.
            }
        }
    }

    private static String qualify(String id) {
        return id.contains(":") ? id : "minecraft:" + id;
    }

    private static void scan(Command command, Map<String, List<String>> tags,
            Map<String, Set<Nbt.CompoundTag>> known, Set<String> limited,
            ArrayDeque<Pending> queue, Set<Pending> seen, List<String> problems) {
        for (CommandScanner.Reference reference : CommandScanner.scan(command.text())) {
            if (reference.nbt() == null) {
                continue;
            }
            List<String> targets;
            if (reference.kind() == CommandScanner.Kind.FUNCTION) {
                targets = List.of(reference.id());
            } else if (reference.kind() == CommandScanner.Kind.FUNCTION_TAG) {
                targets = tags.getOrDefault(reference.id(), List.of());
            } else {
                continue;
            }
            for (String target : targets) {
                Set<Nbt.CompoundTag> sets = known.get(target);
                Pending next = new Pending(target, reference.nbt(), command.storageDerived());
                if (sets == null || seen.contains(next)) {
                    continue;
                }
                if (!sets.contains(reference.nbt()) && sets.size() == 64) {
                    if (limited.add(target)) {
                        problems.add(target + ": argument limit");
                    }
                } else {
                    sets.add(reference.nbt());
                    seen.add(next);
                    queue.add(next);
                }
            }
        }
    }
}
