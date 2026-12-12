/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class StorageStateTest {
    @Test
    void mergeAndPaths() {
        StorageState state = new StorageState();
        state.write("s", "", SnbtParser.parse("{a:{b:\"x\"}}"));
        assertEquals(List.of(new Nbt.CompoundTag(Map.of("b", new Nbt.StringTag("x")))),
                state.arguments("minecraft:s", "a", List.of("b")));
    }

    @Test
    void cartesianAndLimits() {
        StorageState state = new StorageState();
        state.write("s", "a", new Nbt.IntTag(1));
        state.write("s", "a", new Nbt.IntTag(2));
        state.write("s", "b", new Nbt.IntTag(3));
        state.write("s", "b", new Nbt.IntTag(4));
        assertEquals(List.of(SnbtParser.parse("{a:1,b:3}"), SnbtParser.parse("{a:1,b:4}"),
                SnbtParser.parse("{a:2,b:3}"), SnbtParser.parse("{a:2,b:4}")),
                state.arguments("s", "", List.of("a", "b")));
        for (int i = 0; i < 17; i++) {
            state.write("s", "c", new Nbt.IntTag(i));
        }
        assertEquals(16, state.arguments("s", "", List.of("c")).size());
        for (int i = 0; i < 9; i++) {
            state.write("s", "d", new Nbt.IntTag(i));
            state.write("s", "e", new Nbt.IntTag(i));
        }
        assertEquals(64, state.arguments("s", "", List.of("d", "e")).size());
    }

    @Test
    void missingKey() {
        assertEquals(List.of(), new StorageState().arguments("s", "", List.of("missing")));
    }
}
