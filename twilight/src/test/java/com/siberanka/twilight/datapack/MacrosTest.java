/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;

class MacrosTest {
    @Test
    void keys() {
        assertEquals(List.of("item", "count"), Macros.keys("give @s $(item) $(count)"));
        assertEquals(List.of("x", "x"), Macros.keys("$(x) $(x)"));
        assertThrows(IllegalArgumentException.class, () -> Macros.keys("say $(bad key)"));
    }

    @Test
    void substituteBasic() {
        Nbt.CompoundTag args = (Nbt.CompoundTag) SnbtParser.parse("{item:'minecraft:stick[item_model=\"a:b\"]',count:3}");
        assertEquals("give @s minecraft:stick[item_model=\"a:b\"] 3", Macros.substitute("give @s $(item) $(count)", args));
    }

    @Test
    void numbers() {
        Nbt.CompoundTag args = (Nbt.CompoundTag) SnbtParser.parse("{f:1.5f,d:2.0d,b:1b,l:5L}");
        assertEquals("1.5 2 1 5", Macros.substitute("$(f) $(d) $(b) $(l)", args));
    }

    @Test
    void compoundArgument() {
        Nbt.CompoundTag args = (Nbt.CompoundTag) SnbtParser.parse("{c:{x:1}}");
        assertEquals("data merge storage a:b {x:1}", Macros.substitute("data merge storage a:b $(c)", args));
    }

    @Test
    void missingKey() {
        Nbt.CompoundTag args = (Nbt.CompoundTag) SnbtParser.parse("{}");
        assertNull(Macros.substitute("say $(x)", args));
    }

    @Test
    void noRecursion() {
        Nbt.CompoundTag args = (Nbt.CompoundTag) SnbtParser.parse("{a:\"$(b)\",b:\"x\"}");
        assertEquals("say $(b)", Macros.substitute("say $(a)", args));
    }
}
