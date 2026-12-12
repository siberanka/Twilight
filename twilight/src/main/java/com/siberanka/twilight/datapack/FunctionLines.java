/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import java.util.ArrayList;
import java.util.List;

/** Reads function commands and identifies commands nested in execution chains. */
public final class FunctionLines {
    private FunctionLines() {
    }

    /** A command and the location of its first physical line. */
    public record Line(int lineNumber, String text, boolean macro) {
    }

    record Token(int start, int end, String text) {
    }

    /** Reads logical commands from a function file. */
    public static List<Line> read(String file) {
        String[] physical = file.split("\n", -1);
        List<Line> lines = new ArrayList<>();
        int count = 0;
        for (int i = 0; i < physical.length; i++) {
            int first = i + 1;
            StringBuilder line = new StringBuilder(physical[i].strip());
            while (line.length() > 0 && line.charAt(line.length() - 1) == '\\') {
                line.setLength(line.length() - 1);
                String trimmed = line.toString().stripTrailing();
                line.setLength(0);
                line.append(trimmed);
                if (i + 1 >= physical.length) {
                    break;
                }
                line.append(' ');
                line.append(physical[++i].strip());
            }
            if (++count > 65_536) {
                throw new IllegalArgumentException("too many lines");
            }
            if (line.length() > 2_000_000) {
                throw new IllegalArgumentException("line too long");
            }
            String text = line.toString();
            if (text.isEmpty() || text.startsWith("#")) {
                continue;
            }
            boolean macro = text.startsWith("$");
            lines.add(new Line(first, macro ? text.substring(1) : text, macro));
        }
        return lines;
    }

    /** Returns the innermost command, or null for invalid or incomplete chains. */
    public static String runTarget(String command) {
        String current = command;
        while (true) {
            List<Token> tokens = tokens(current);
            if (tokens == null) {
                return null;
            }
            if (tokens.isEmpty()) {
                return current;
            }
            String name = tokens.get(0).text();
            if (!name.equals("execute") && !name.equals("return")) {
                return current;
            }
            int runEnd = -1;
            for (int i = 1; i < tokens.size(); i++) {
                Token token = tokens.get(i);
                if (token.text().equals("run")) {
                    runEnd = token.end();
                    break;
                }
                if (name.equals("return")) {
                    return current;
                }
            }
            if (runEnd < 0) {
                return name.equals("execute") ? null : current;
            }
            current = current.substring(runEnd).stripLeading();
        }
    }

    static List<Token> tokens(String current) {
            List<Token> tokens = new ArrayList<>();
            List<Character> brackets = new ArrayList<>();
            char quote = 0;
            boolean escaped = false;
            int start = -1;
            for (int i = 0; i < current.length(); i++) {
                char c = current.charAt(i);
                if (quote != 0) {
                    if (escaped) {
                        escaped = false;
                    } else if (c == '\\') {
                        escaped = true;
                    } else if (c == quote) {
                        quote = 0;
                    }
                } else if (c == '"' || c == '\'') {
                    quote = c;
                } else if (c == '[' || c == '{') {
                    brackets.add(c);
                } else if (c == ']' || c == '}') {
                    if (brackets.isEmpty() || brackets.remove(brackets.size() - 1) != (c == ']' ? '[' : '{')) {
                        return null;
                    }
                }
                if (start < 0 && !Character.isWhitespace(c)) {
                    start = i;
                }
                if (start >= 0 && Character.isWhitespace(c) && quote == 0 && brackets.isEmpty()) {
                    tokens.add(new Token(start, i, current.substring(start, i)));
                    start = -1;
                }
            }
            if (quote != 0 || !brackets.isEmpty()) {
                return null;
            }
            if (start >= 0) {
                tokens.add(new Token(start, current.length(), current.substring(start)));
            }
            return tokens;
    }
}
