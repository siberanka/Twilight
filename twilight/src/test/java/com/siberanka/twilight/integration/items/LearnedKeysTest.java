/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.items;

import org.junit.jupiter.api.Test;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class LearnedKeysTest {
    @Test void newKnownDuplicateAndFull() {
        LearnedKeys keys = new LearnedKeys(2);
        keys.known(Set.of("known"));
        assertFalse(keys.add("known"));
        assertTrue(keys.add("first"));
        assertFalse(keys.add("first"));
        assertFalse(keys.full());
        assertTrue(keys.add("second"));
        assertTrue(keys.full());
        assertFalse(keys.add("third"));
    }

    @Test void knownSetIsReplaced() {
        LearnedKeys keys = new LearnedKeys(2);
        keys.known(Set.of("old"));
        keys.known(Set.of("new"));
        assertTrue(keys.add("old"));
        assertFalse(keys.add("new"));
    }
}
