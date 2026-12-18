/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.source;

import org.junit.jupiter.api.Test;
import java.util.Optional;
import java.util.OptionalInt;
import static org.junit.jupiter.api.Assertions.assertEquals;

class BukkitItemCollectorKeyTest {
    @Test void descriptorKeys() {
        assertEquals("minecraft:stick|example:wand|", BukkitItemCollector.key(
                new CustomItemDescriptor("test", "minecraft:stick", Optional.of("example:wand"), OptionalInt.empty(), "Wand")));
        assertEquals("minecraft:stick||42", BukkitItemCollector.key(
                new CustomItemDescriptor("test", "minecraft:stick", Optional.empty(), OptionalInt.of(42), "Wand")));
        assertEquals("minecraft:stick|example:wand|42", BukkitItemCollector.key(
                new CustomItemDescriptor("test", "minecraft:stick", Optional.of("example:wand"), OptionalInt.of(42), "Wand")));
    }
}
