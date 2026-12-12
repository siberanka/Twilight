/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CommandScannerTest {
    @Test
    void give() {
        var ref = CommandScanner.scan("give @a[tag=x] minecraft:stick[item_model=\"a:b\"] 3").get(0);
        assertEquals(CommandScanner.Kind.ITEM, ref.kind());
        assertEquals("minecraft:stick", ref.id());
        assertEquals(new Nbt.StringTag("a:b"), ref.item().components().get("minecraft:item_model"));
    }

    @Test
    void itemReplace() {
        assertEquals("minecraft:stone", CommandScanner.scan("item replace entity @s weapon.mainhand with stone").get(0).id());
        assertEquals("minecraft:diamond", CommandScanner.scan("item replace block ~ ~1 ~ container.0 with diamond").get(0).id());
        assertEquals(List.of(), CommandScanner.scan("item replace entity @s weapon.mainhand from entity @p weapon.offhand"));
    }

    @Test
    void loot() {
        assertEquals(new CommandScanner.Reference(CommandScanner.Kind.LOOT_TABLE, "demo:chests/a", null, null), CommandScanner.scan("loot give @s loot demo:chests/a").get(0));
        assertEquals(new CommandScanner.Reference(CommandScanner.Kind.LOOT_TABLE, "minecraft:gameplay/fishing", null, null), CommandScanner.scan("loot spawn ~ ~ ~ fish gameplay/fishing ~ ~ ~ mainhand").get(0));
        assertEquals(new CommandScanner.Reference(CommandScanner.Kind.INLINE_LOOT_TABLE, null, null, new Nbt.CompoundTag(Map.of("pools", new Nbt.ListTag(List.of())))), CommandScanner.scan("loot replace entity @s armor.head 1 loot {pools:[]}").get(0));
        assertEquals(List.of(), CommandScanner.scan("loot give @s kill @e[limit=1]"));
    }

    @Test
    void functions() {
        assertEquals(new CommandScanner.Reference(CommandScanner.Kind.FUNCTION, "demo:a", null, null), CommandScanner.scan("function demo:a").get(0));
        assertEquals(new CommandScanner.Reference(CommandScanner.Kind.FUNCTION_TAG, "demo:tick", null, null), CommandScanner.scan("function #demo:tick").get(0));
        assertEquals(new CommandScanner.Reference(CommandScanner.Kind.FUNCTION, "demo:m", null, new Nbt.CompoundTag(Map.of("x", new Nbt.IntTag(1)))), CommandScanner.scan("function demo:m {x:1}").get(0));
        assertEquals(new CommandScanner.Reference(CommandScanner.Kind.FUNCTION, "demo:m", null, null), CommandScanner.scan("function demo:m with storage demo:s path").get(0));
        assertEquals(new CommandScanner.Reference(CommandScanner.Kind.FUNCTION, "demo:later", null, null), CommandScanner.scan("schedule function demo:later 10t replace").get(0));
        assertEquals(List.of(), CommandScanner.scan("schedule clear demo:later"));
    }

    @Test
    void executeWrapped() {
        assertEquals("minecraft:diamond", CommandScanner.scan("execute as @a at @s if block ~ ~-1 ~ stone run give @s diamond").get(0).id());
    }

    @Test
    void badArgumentsAreProblems() {
        assertEquals(List.of(), CommandScanner.scan("give @s Stick"));
        assertEquals(1, CommandScanner.problems("give @s Stick").size());
    }

    @Test
    void macroIsDynamic() {
        assertEquals(List.of(), CommandScanner.scan("give @s $(item)"));
        assertEquals(List.of("macro line: dynamic"), CommandScanner.problems("give @s $(item)"));
    }

    @Test
    void randomInputNeverThrows() {
        Random random = new Random(12345L);
        String alphabet = "give item loot function schedule replace with @s[]{}\"' ~0123 :#$()";
        for (int i = 0; i < 2_000; i++) {
            StringBuilder input = new StringBuilder();
            int length = random.nextInt(100);
            for (int j = 0; j < length; j++) {
                input.append(alphabet.charAt(random.nextInt(alphabet.length())));
            }
            String value = input.toString();
            assertDoesNotThrow(() -> CommandScanner.scan(value));
            assertDoesNotThrow(() -> CommandScanner.problems(value));
        }
    }
}
