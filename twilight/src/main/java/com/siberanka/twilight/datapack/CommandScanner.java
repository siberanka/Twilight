/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import java.util.ArrayList;
import java.util.List;

/** Finds item, loot table and function references in a command. */
public final class CommandScanner {
    private CommandScanner() {
    }

    /** A reference and its optional parsed data. */
    public record Reference(Kind kind, String id, ItemStackParser.ItemStack item, Nbt.CompoundTag nbt) {
    }

    /** Supported reference kinds. */
    public enum Kind { ITEM, LOOT_TABLE, INLINE_LOOT_TABLE, FUNCTION, FUNCTION_TAG }

    /** Returns references in the command. */
    public static List<Reference> scan(String command) {
        List<Reference> references = new ArrayList<>();
        collect(command, references, new ArrayList<>());
        return references;
    }

    /** Returns reasons why arguments were skipped. */
    public static List<String> problems(String command) {
        List<String> problems = new ArrayList<>();
        collect(command, new ArrayList<>(), problems);
        return problems;
    }

    private static void collect(String command, List<Reference> references, List<String> problems) {
        if (command == null) {
            return;
        }
        if (command.contains("$(")) {
            problems.add("macro line: dynamic");
            return;
        }
        String target = FunctionLines.runTarget(command);
        if (target == null) {
            return;
        }
        List<FunctionLines.Token> tokens = FunctionLines.tokens(target);
        if (tokens == null || tokens.isEmpty()) {
            return;
        }
        String name = tokens.get(0).text();
        try {
            if (name.equals("give") && tokens.size() > 2) {
                addItem(target, tokens.get(2), references);
            } else if (name.equals("item") && tokens.size() > 2 && tokens.get(1).text().equals("replace")) {
                for (int i = 2; i + 1 < tokens.size(); i++) {
                    if (tokens.get(i).text().equals("from")) {
                        break;
                    }
                    if (tokens.get(i).text().equals("with")) {
                        addItem(target, tokens.get(i + 1), references);
                        break;
                    }
                }
            } else if (name.equals("loot")) {
                for (int i = 2; i < tokens.size(); i++) {
                    String source = tokens.get(i).text();
                    if (source.equals("loot") || source.equals("fish")) {
                        if (i + 1 < tokens.size()) {
                            FunctionLines.Token token = tokens.get(i + 1);
                            if (token.text().startsWith("{")) {
                                Nbt value = SnbtParser.parsePrefix(target, token.start()).value();
                                if (value instanceof Nbt.CompoundTag compound) {
                                    references.add(new Reference(Kind.INLINE_LOOT_TABLE, null, null, compound));
                                }
                            } else {
                                references.add(new Reference(Kind.LOOT_TABLE, qualify(token.text()), null, null));
                            }
                        }
                        break;
                    }
                    if (source.equals("kill") || source.equals("mine")) {
                        break;
                    }
                }
            } else if (name.equals("function") && tokens.size() > 1) {
                Nbt.CompoundTag argument = null;
                if (tokens.size() > 2 && tokens.get(2).text().startsWith("{")) {
                    Nbt value = SnbtParser.parsePrefix(target, tokens.get(2).start()).value();
                    if (value instanceof Nbt.CompoundTag compound) {
                        argument = compound;
                    }
                }
                addFunction(tokens.get(1).text(), argument, references);
            } else if (name.equals("schedule") && tokens.size() > 2 && tokens.get(1).text().equals("function")) {
                addFunction(tokens.get(2).text(), null, references);
            }
        } catch (SnbtException exception) {
            problems.add(exception.getMessage());
        }
    }

    private static void addItem(String command, FunctionLines.Token token, List<Reference> references) {
        ItemStackParser.ItemStack item = ItemStackParser.parse(command, token.start());
        references.add(new Reference(Kind.ITEM, item.id(), item, null));
    }

    private static void addFunction(String id, Nbt.CompoundTag nbt, List<Reference> references) {
        boolean tag = id.startsWith("#");
        String value = tag ? id.substring(1) : id;
        references.add(new Reference(tag ? Kind.FUNCTION_TAG : Kind.FUNCTION, qualify(value), null, nbt));
    }

    private static String qualify(String id) {
        return id.contains(":") ? id : "minecraft:" + id;
    }
}
