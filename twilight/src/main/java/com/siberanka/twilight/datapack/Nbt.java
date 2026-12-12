/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A typed NBT value. */
public sealed interface Nbt {
    /** Converts this value to JSON. */
    JsonElement toJson();

    /** A byte value. */
    record ByteTag(byte value) implements Nbt {
        @Override
        public JsonElement toJson() {
            return new JsonPrimitive(value);
        }
    }

    /** A short value. */
    record ShortTag(short value) implements Nbt {
        @Override
        public JsonElement toJson() {
            return new JsonPrimitive(value);
        }
    }

    /** An integer value. */
    record IntTag(int value) implements Nbt {
        @Override
        public JsonElement toJson() {
            return new JsonPrimitive(value);
        }
    }

    /** A long value. */
    record LongTag(long value) implements Nbt {
        @Override
        public JsonElement toJson() {
            return new JsonPrimitive(value);
        }
    }

    /** A float value. */
    record FloatTag(float value) implements Nbt {
        @Override
        public JsonElement toJson() {
            return new JsonPrimitive(value);
        }
    }

    /** A double value. */
    record DoubleTag(double value) implements Nbt {
        @Override
        public JsonElement toJson() {
            return new JsonPrimitive(value);
        }
    }

    /** A string value. */
    record StringTag(String value) implements Nbt {
        @Override
        public JsonElement toJson() {
            return new JsonPrimitive(value);
        }
    }

    /** An array of bytes. */
    record ByteArrayTag(byte[] values) implements Nbt {
        @Override
        public boolean equals(Object other) {
            return other instanceof ByteArrayTag tag && Arrays.equals(values, tag.values);
        }

        @Override
        public int hashCode() {
            return Arrays.hashCode(values);
        }

        @Override
        public JsonElement toJson() {
            JsonArray result = new JsonArray();
            for (byte value : values) {
                result.add(value);
            }
            return result;
        }
    }

    /** An array of integers. */
    record IntArrayTag(int[] values) implements Nbt {
        @Override
        public boolean equals(Object other) {
            return other instanceof IntArrayTag tag && Arrays.equals(values, tag.values);
        }

        @Override
        public int hashCode() {
            return Arrays.hashCode(values);
        }

        @Override
        public JsonElement toJson() {
            JsonArray result = new JsonArray();
            for (int value : values) {
                result.add(value);
            }
            return result;
        }
    }

    /** An array of longs. */
    record LongArrayTag(long[] values) implements Nbt {
        @Override
        public boolean equals(Object other) {
            return other instanceof LongArrayTag tag && Arrays.equals(values, tag.values);
        }

        @Override
        public int hashCode() {
            return Arrays.hashCode(values);
        }

        @Override
        public JsonElement toJson() {
            JsonArray result = new JsonArray();
            for (long value : values) {
                result.add(value);
            }
            return result;
        }
    }

    /** An immutable ordered sequence of values. */
    record ListTag(List<Nbt> values) implements Nbt {
        public ListTag {
            values = List.copyOf(values);
        }

        @Override
        public JsonElement toJson() {
            JsonArray result = new JsonArray();
            for (Nbt value : values) {
                result.add(value.toJson());
            }
            return result;
        }
    }

    /** An immutable insertion-ordered mapping. */
    record CompoundTag(Map<String, Nbt> values) implements Nbt {
        public CompoundTag {
            values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
        }

        @Override
        public JsonElement toJson() {
            JsonObject result = new JsonObject();
            values.forEach((key, value) -> result.add(key, value.toJson()));
            return result;
        }
    }
}
