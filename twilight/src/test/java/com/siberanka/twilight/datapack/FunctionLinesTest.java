/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FunctionLinesTest {
    @Test
    void continuationAndComments() {
        assertEquals(List.of(
                new FunctionLines.Line(2, "give @s stone 1", false),
                new FunctionLines.Line(5, "say $(x)", true),
                new FunctionLines.Line(6, "/say hi", false)),
                FunctionLines.read("# c\n give @s stone \\\n  1\n\n$say $(x)\r\n/say hi"));
    }

    @Test
    void danglingContinuation() {
        assertEquals(List.of(new FunctionLines.Line(1, "say a", false)), FunctionLines.read("say a \\"));
    }

    @Test
    void executeChains() {
        assertEquals("give @s diamond", FunctionLines.runTarget("execute as @a at @s run give @s diamond"));
        assertEquals("summon zombie", FunctionLines.runTarget("execute if entity @s[tag=run] run execute as @p run summon zombie"));
        assertEquals("say ok", FunctionLines.runTarget("execute if data storage a:b {k:\"x run y\"} run say ok"));
        assertNull(FunctionLines.runTarget("execute if entity @s"));
        assertEquals("say run", FunctionLines.runTarget("say run"));
        assertEquals("give @s stone", FunctionLines.runTarget("return run give @s stone"));
        assertNull(FunctionLines.runTarget("execute if data storage a:b {k:\"x"));
    }

    @Test
    void limits() {
        String input = "x\n".repeat(65_536) + "x";
        assertThrows(IllegalArgumentException.class, () -> FunctionLines.read(input));
        assertThrows(IllegalArgumentException.class, () -> FunctionLines.read("x".repeat(2_000_001)));
    }

    @Test
    void randomInputNeverThrows() {
        Random random = new Random(12345L);
        String alphabet = "execute run return \"'[]{}\\ $#\n";
        for (int i = 0; i < 2_000; i++) {
            StringBuilder input = new StringBuilder();
            int length = random.nextInt(100);
            for (int j = 0; j < length; j++) {
                input.append(alphabet.charAt(random.nextInt(alphabet.length())));
            }
            String value = input.toString();
            assertEquals(FunctionLines.read(value), FunctionLines.read(value));
            assertEquals(FunctionLines.runTarget(value), FunctionLines.runTarget(value));
        }
    }
}
