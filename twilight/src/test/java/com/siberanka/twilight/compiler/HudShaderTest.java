/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class HudShaderTest {
    private static final String SHADER = """
            #define HEIGHT_BIT 13
            #define MAX_BIT 10
            #define ADD_OFFSET 4095
            #define DEFAULT_OFFSET 10
            void main() {
              int bit = int(pos.y) >> HEIGHT_BIT;
              if (((bit >> MAX_BIT) & 1) == 1) {
                int id = bit - (1 << MAX_BIT);
                pos.y -= (bit << HEIGHT_BIT) + ADD_OFFSET + DEFAULT_OFFSET;
                float xGui = 0; float yGui = 0; float layer = 0; float opacity = 1; int property = 0;
                switch (id) {
                  case 1: break;
                  case 2: xGui = ui.x * 35.0 / 100.0; yGui = ui.y * 100.0 / 100.0; break;
                  case 3: xGui = ui.x * 50.0 / 100.0; break;
                  case 4: xGui = ui.x * 65.0 / 100.0; yGui = ui.y * 100.0 / 100.0; break;
                  case 5: layer = -2.5; opacity = 0.75; property = 7; break;
                }
              }
            }
            """;

    @Test
    void parsesMultilineAndSingleLineShaders() {
        for (String source : new String[]{SHADER, SHADER.replace('\n', ' ')}) {
            HudShader shader = HudShader.parse(source);
            assertNotNull(shader);
            assertEquals(13, shader.heightBit());
            assertEquals(10, shader.maxBit());
            assertEquals(4095, shader.addOffset());
            assertEquals(10, shader.defaultOffset());
            assertEquals(Map.of(
                    1, new HudShader.Anchor(1, 0, 0, 0, 1, 0),
                    2, new HudShader.Anchor(2, 35, 100, 0, 1, 0),
                    3, new HudShader.Anchor(3, 50, 0, 0, 1, 0),
                    4, new HudShader.Anchor(4, 65, 100, 0, 1, 0),
                    5, new HudShader.Anchor(5, 0, 0, -2.5, 0.75, 7)), shader.anchors());
        }
    }

    @Test
    void decodesFlaggedAndOrdinaryAscents() {
        HudShader shader = HudShader.parse(SHADER);
        assertNotNull(shader);
        // 8409010 = 1026 * 8192 + 4018; 4018 - 4095 - 10 = -87.
        assertEquals(new HudShader.Decoded(2, 87), shader.decode(-8409010));
        assertNull(shader.decode(7));
        assertNull(shader.decode(-3));
        assertNull(shader.decode(0));
        assertNull(shader.decode(-8192));
    }

    @Test
    void rejectsIncompleteAndOversizedShaders() {
        assertNull(HudShader.parse(null));
        assertNull(HudShader.parse("garbage"));
        assertNull(HudShader.parse(SHADER.replace("#define MAX_BIT 10", "")));
        assertNull(HudShader.parse(SHADER.replace("bit >> MAX_BIT", "bit >> 10")));
        assertNull(HudShader.parse(SHADER + " ".repeat(65536)));
        assertNull(HudShader.parse(SHADER + "case 9: break;".repeat(4096)));
    }

    @Test
    void findsOnlyTheBaseShaderPath() {
        assertEquals("shader", HudShader.find(path -> {
            assertEquals("assets/minecraft/shaders/core/rendertype_text.vsh", path);
            return "shader";
        }));
        assertNull(HudShader.find(path -> null));
    }
}
