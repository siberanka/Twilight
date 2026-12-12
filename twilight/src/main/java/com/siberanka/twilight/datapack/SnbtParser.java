/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Parses SNBT values and reports errors with character positions. */
public final class SnbtParser {
    private static final int MAX_LENGTH = 2_097_152;
    private static final int MAX_DEPTH = 512;
    private final String text;
    private int pos;
    private int depth;

    private SnbtParser(String text, int start) {
        if (text == null) {
            throw new SnbtException("expected input", 0);
        }
        if (text.length() > MAX_LENGTH) {
            throw new SnbtException("input too long", MAX_LENGTH);
        }
        if (start < 0 || start > text.length()) {
            throw new SnbtException("invalid start", start);
        }
        this.text = text;
        this.pos = start;
    }

    /** A parsed value and the position immediately following it. */
    public record ParseResult(Nbt value, int end) {
    }

    /** Parses one complete value. */
    public static Nbt parse(String text) {
        SnbtParser parser = new SnbtParser(text, 0);
        Nbt result = parser.value();
        parser.space();
        if (parser.pos != text.length()) {
            throw parser.error("unexpected trailing input");
        }
        return result;
    }

    /** Parses one complete compound. */
    public static Nbt parseCompound(String text) {
        Nbt result = parse(text);
        if (!(result instanceof Nbt.CompoundTag)) {
            int position = 0;
            while (position < text.length() && Character.isWhitespace(text.charAt(position))) {
                position++;
            }
            throw new SnbtException("expected compound", position);
        }
        return result;
    }

    /** Parses a value beginning at the given position. */
    public static ParseResult parsePrefix(String text, int start) {
        SnbtParser parser = new SnbtParser(text, start);
        Nbt result = parser.value();
        return new ParseResult(result, parser.pos);
    }

    private SnbtException error(String message) {
        return new SnbtException(message, pos);
    }

    private void space() {
        while (pos < text.length() && Character.isWhitespace(text.charAt(pos))) {
            pos++;
        }
    }

    private boolean take(char c) {
        space();
        if (pos < text.length() && text.charAt(pos) == c) {
            pos++;
            return true;
        }
        return false;
    }

    private void expect(char c) {
        if (!take(c)) {
            throw error("expected '" + c + "'");
        }
    }

    private void enter() {
        if (depth >= MAX_DEPTH) {
            throw error("nesting limit exceeded");
        }
        depth++;
    }

    private Nbt value() {
        space();
        if (pos >= text.length()) {
            throw error("expected value");
        }
        char c = text.charAt(pos);
        if (c == '{') {
            return compound();
        }
        if (c == '[') {
            return listOrArray();
        }
        if (c == '"' || c == '\'') {
            return new Nbt.StringTag(quoted());
        }
        int start = pos;
        String token = unquoted();
        if ((token.equals("bool") || token.equals("uuid")) && takeOperationOpen()) {
            return operation(token);
        }
        return unquotedOrNumber(token, start, 0);
    }

    private boolean takeOperationOpen() {
        int saved = pos;
        if (take('(')) {
            return true;
        }
        pos = saved;
        return false;
    }

    private Nbt operation(String name) {
        enter();
        if (name.equals("bool")) {
            Nbt argument = value();
            expect(')');
            boolean truth = switch (argument) {
                case Nbt.ByteTag n -> n.value() != 0;
                case Nbt.ShortTag n -> n.value() != 0;
                case Nbt.IntTag n -> n.value() != 0;
                case Nbt.LongTag n -> n.value() != 0;
                case Nbt.FloatTag n -> n.value() != 0;
                case Nbt.DoubleTag n -> n.value() != 0;
                default -> false;
            };
            depth--;
            return new Nbt.ByteTag((byte) (truth ? 1 : 0));
        }
        space();
        int start = pos;
        String argument;
        if (pos < text.length() && (text.charAt(pos) == '"' || text.charAt(pos) == '\'')) {
            argument = quoted();
        } else {
            argument = unquoted();
        }
        expect(')');
        if (!argument.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")) {
            throw new SnbtException("invalid UUID", start);
        }
        UUID uuid = UUID.fromString(argument);
        long most = uuid.getMostSignificantBits();
        long least = uuid.getLeastSignificantBits();
        depth--;
        return new Nbt.IntArrayTag(new int[] {(int) (most >>> 32), (int) most,
                (int) (least >>> 32), (int) least});
    }

    private Nbt compound() {
        enter();
        pos++;
        Map<String, Nbt> values = new LinkedHashMap<>();
        if (!take('}')) {
            do {
                space();
                String key;
                if (pos < text.length() && (text.charAt(pos) == '"' || text.charAt(pos) == '\'')) {
                    key = quoted();
                } else {
                    key = unquoted();
                }
                expect(':');
                values.put(key, value());
                if (take('}')) {
                    break;
                }
                expect(',');
            } while (!take('}'));
        }
        depth--;
        return new Nbt.CompoundTag(values);
    }

    private Nbt listOrArray() {
        enter();
        pos++;
        space();
        char kind = 0;
        if (pos + 1 < text.length() && (text.charAt(pos) == 'B' || text.charAt(pos) == 'I'
                || text.charAt(pos) == 'L')) {
            int saved = pos;
            char candidate = text.charAt(pos++);
            if (take(';')) {
                kind = candidate;
            } else {
                pos = saved;
            }
        }
        List<Nbt> values = new ArrayList<>();
        if (!take(']')) {
            do {
                if (kind == 0) {
                    values.add(value());
                } else {
                    space();
                    int start = pos;
                    String token = unquoted();
                    Nbt item = unquotedOrNumber(token, start, kind);
                    boolean valid = switch (kind) {
                        case 'B' -> item instanceof Nbt.ByteTag || item instanceof Nbt.IntTag;
                        case 'I' -> item instanceof Nbt.IntTag;
                        case 'L' -> item instanceof Nbt.IntTag || item instanceof Nbt.LongTag;
                        default -> false;
                    };
                    if (!valid) {
                        throw new SnbtException("invalid array element", start);
                    }
                    if (kind == 'B' && item instanceof Nbt.IntTag number
                            && (number.value() < Byte.MIN_VALUE || number.value() > Byte.MAX_VALUE)) {
                        throw new SnbtException("array element out of range", start);
                    }
                    values.add(item);
                }
                if (take(']')) {
                    break;
                }
                expect(',');
            } while (!take(']'));
        }
        depth--;
        if (kind == 'B') {
            byte[] result = new byte[values.size()];
            for (int i = 0; i < result.length; i++) {
                Nbt item = values.get(i);
                result[i] = item instanceof Nbt.ByteTag b ? b.value() : (byte) ((Nbt.IntTag) item).value();
            }
            return new Nbt.ByteArrayTag(result);
        }
        if (kind == 'I') {
            int[] result = new int[values.size()];
            for (int i = 0; i < result.length; i++) {
                result[i] = ((Nbt.IntTag) values.get(i)).value();
            }
            return new Nbt.IntArrayTag(result);
        }
        if (kind == 'L') {
            long[] result = new long[values.size()];
            for (int i = 0; i < result.length; i++) {
                Nbt item = values.get(i);
                result[i] = item instanceof Nbt.LongTag l ? l.value() : ((Nbt.IntTag) item).value();
            }
            return new Nbt.LongArrayTag(result);
        }
        return new Nbt.ListTag(values);
    }

    private String quoted() {
        char delimiter = text.charAt(pos++);
        StringBuilder result = new StringBuilder();
        while (pos < text.length()) {
            char c = text.charAt(pos++);
            if (c == delimiter) {
                return result.toString();
            }
            if (c != '\\') {
                result.append(c);
                continue;
            }
            if (pos >= text.length()) {
                throw error("unfinished escape");
            }
            char escape = text.charAt(pos++);
            switch (escape) {
                case '\\', '\'', '"' -> result.append(escape);
                case 'n' -> result.append('\n');
                case 't' -> result.append('\t');
                case 'b' -> result.append('\b');
                case 'f' -> result.append('\f');
                case 'r' -> result.append('\r');
                case 's' -> result.append(' ');
                case 'x' -> appendHex(result, 2);
                case 'u' -> appendHex(result, 4);
                case 'U' -> appendHex(result, 8);
                case 'N' -> appendName(result);
                default -> throw error("unknown escape");
            }
        }
        throw error("unclosed string");
    }

    private void appendHex(StringBuilder result, int length) {
        int start = pos;
        long code = 0;
        for (int i = 0; i < length; i++) {
            if (pos >= text.length()) {
                throw error("incomplete hexadecimal escape");
            }
            int digit = Character.digit(text.charAt(pos), 16);
            if (digit < 0 || text.charAt(pos) > 127) {
                throw error("invalid hexadecimal escape");
            }
            code = code * 16 + digit;
            pos++;
        }
        if (code > Character.MAX_CODE_POINT || code >= 0xD800 && code <= 0xDFFF) {
            throw new SnbtException("invalid code point", start);
        }
        result.appendCodePoint((int) code);
    }

    private void appendName(StringBuilder result) {
        if (pos >= text.length() || text.charAt(pos++) != '{') {
            throw error("expected character name");
        }
        int start = pos;
        while (pos < text.length() && text.charAt(pos) != '}') {
            pos++;
        }
        if (pos == text.length()) {
            throw error("unclosed character name");
        }
        String name = text.substring(start, pos++);
        try {
            result.appendCodePoint(Character.codePointOf(name));
        } catch (IllegalArgumentException exception) {
            throw new SnbtException("unknown character name", start);
        }
    }

    private String unquoted() {
        int start = pos;
        while (pos < text.length() && isUnquoted(text.charAt(pos))) {
            pos++;
        }
        if (pos == start) {
            throw error("expected unquoted value");
        }
        return text.substring(start, pos);
    }

    private static boolean isUnquoted(char c) {
        return c >= '0' && c <= '9' || c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z'
                || c == '_' || c == '-' || c == '.' || c == '+';
    }

    private Nbt unquotedOrNumber(String token, int start, int arrayKind) {
        if (token.equals("true")) {
            return new Nbt.ByteTag((byte) 1);
        }
        if (token.equals("false")) {
            return new Nbt.ByteTag((byte) 0);
        }
        String lower = token.toLowerCase(Locale.ROOT);
        int signLength = lower.startsWith("+") || lower.startsWith("-") ? 1 : 0;
        if (lower.startsWith("0x", signLength) || lower.startsWith("0b", signLength)) {
            int radix = lower.charAt(signLength + 1) == 'x' ? 16 : 2;
            int end = signLength + 2;
            while (end < lower.length() && Character.digit(lower.charAt(end), radix) >= 0) {
                end++;
            }
            String suffix = lower.substring(end);
            if (end > signLength + 2 && integerSuffix(suffix)) {
                String digits = lower.substring(signLength + 2, end);
                if (signLength == 1 && lower.charAt(0) == '-') {
                    digits = "-" + digits;
                }
                return integer(digits, radix, suffix, start, arrayKind);
            }
            // Hexadecimal digits are consumed first, so a byte suffix needs a signedness marker.
            return new Nbt.StringTag(token);
        }
        String normalized = lower.replace("_", "");
        boolean separatorsValid = true;
        for (int i = 0; i < lower.length(); i++) {
            if (lower.charAt(i) == '_' && (i == 0 || i + 1 == lower.length()
                    || !isDigit(lower.charAt(i - 1)) || !isDigit(lower.charAt(i + 1)))) {
                separatorsValid = false;
                break;
            }
        }
        if (!separatorsValid) {
            if (normalized.matches("[+-]?[0-9]+(?:[su]?[bsil]|[fd])?")) {
                throw new SnbtException("invalid numeric separator", start);
            }
            return new Nbt.StringTag(token);
        }
        int numberEnd = normalized.startsWith("+") || normalized.startsWith("-") ? 1 : 0;
        while (numberEnd < normalized.length() && isDigit(normalized.charAt(numberEnd))) {
            numberEnd++;
        }
        String suffix = normalized.substring(numberEnd);
        if (numberEnd > signLength && integerSuffix(suffix)) {
            return integer(normalized.substring(0, numberEnd), 10, suffix, start, arrayKind);
        }
        if (normalized.matches("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:e[+-]?[0-9]+)?[fd]?")) {
            char last = normalized.charAt(normalized.length() - 1);
            boolean isFloat = last == 'f';
            boolean hasSuffix = isFloat || last == 'd';
            String number = hasSuffix ? normalized.substring(0, normalized.length() - 1) : normalized;
            try {
                if (isFloat) {
                    float result = Float.parseFloat(number);
                    if (!Float.isFinite(result)) {
                        throw new SnbtException("number out of range", start);
                    }
                    return new Nbt.FloatTag(result);
                }
                double result = Double.parseDouble(number);
                if (!Double.isFinite(result)) {
                    throw new SnbtException("number out of range", start);
                }
                return new Nbt.DoubleTag(result);
            } catch (NumberFormatException exception) {
                throw new SnbtException("invalid number", start);
            }
        }
        return new Nbt.StringTag(token);
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean integerSuffix(String suffix) {
        return suffix.isEmpty() || suffix.matches("[su]?[bsil]");
    }

    private Nbt integer(String digits, int radix, String suffix, int start, int arrayKind) {
        char type = suffix.isEmpty() ? (arrayKind == 'L' ? 'l' : 'i') : suffix.charAt(suffix.length() - 1);
        int bits = switch (type) {
            case 'b' -> 8;
            case 's' -> 16;
            case 'l' -> 64;
            default -> 32;
        };
        boolean unsigned = suffix.length() == 2 && suffix.charAt(0) == 'u';
        int first = digits.startsWith("-") || digits.startsWith("+") ? 1 : 0;
        int sign = first;
        while (first < digits.length() - 1 && digits.charAt(first) == '0') {
            first++;
        }
        int maxDigits = radix == 10 ? 20 : radix == 16 ? 16 : 64;
        if (digits.length() - first > maxDigits) {
            throw new SnbtException("number out of range", start);
        }
        digits = digits.substring(0, sign) + digits.substring(first);
        BigInteger number = new BigInteger(digits, radix);
        BigInteger min = unsigned ? BigInteger.ZERO : BigInteger.ONE.shiftLeft(bits - 1).negate();
        BigInteger max = BigInteger.ONE.shiftLeft(unsigned ? bits : bits - 1).subtract(BigInteger.ONE);
        if (number.compareTo(min) < 0 || number.compareTo(max) > 0) {
            throw new SnbtException("number out of range", start);
        }
        return switch (type) {
            case 'b' -> new Nbt.ByteTag(number.byteValue());
            case 's' -> new Nbt.ShortTag(number.shortValue());
            case 'l' -> new Nbt.LongTag(number.longValue());
            default -> new Nbt.IntTag(number.intValue());
        };
    }
}
