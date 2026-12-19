/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.menu;

import org.junit.jupiter.api.Test;

import java.util.EnumSet;

import static org.junit.jupiter.api.Assertions.*;

class SourceSettingsTest {
    private static final String DEFAULT = """
            sources:
              # comment lines ...
              auto-discover: true
              # comment lines ...
              providers:
                itemsadder: auto
                nexo: auto
                craftengine: auto
                oraxen: auto
                bettermodel: auto
                modelengine: auto
                customnameplates: auto
                betterhud: auto
                realisticseasons: auto
              # Datapacks of the server's worlds (custom biomes, item models and fonts).
              datapacks: true
              # More resource packs or datapacks ...
              additional: []

            geyser:
            """;

    @Test
    void providerEditPreservesDefaultTextAndLineEndings() {
        String expected = DEFAULT.replace("nexo: auto", "nexo: off");
        assertEquals(expected, SourceSettings.withProvider(DEFAULT, "nexo", "off"));
        String crlf = DEFAULT.replace("\n", "\r\n");
        assertEquals(expected.replace("\n", "\r\n"), SourceSettings.withProvider(crlf, "nexo", "off"));
    }

    @Test
    void providerPreservesCommentAndSpelling() {
        String text = "sources:\n  providers:\n    oraxen: generated # keep\n    Model-Engine: true\n";
        assertEquals("sources:\n  providers:\n    oraxen: auto # keep\n    Model-Engine: true\n",
                SourceSettings.withProvider(text, "oraxen", "auto"));
        assertEquals("sources:\n  providers:\n    oraxen: generated # keep\n    Model-Engine: off\n",
                SourceSettings.withProvider(text, "modelengine", "off"));
    }

    @Test
    void providerInsertionAndMissingSections() {
        assertEquals("sources:\n  providers:\n    nexo: auto\n    oraxen: off\n  datapacks: true\n",
                SourceSettings.withProvider("sources:\n  providers:\n    nexo: auto\n  datapacks: true\n", "oraxen", "off"));
        assertEquals("sources:\n  providers:\n    nexo: off\n",
                SourceSettings.withProvider("sources:\n  providers: {}\n", "nexo", "off"));
        assertEquals("other: true\n\nsources:\n  providers:\n    nexo: off",
                SourceSettings.withProvider("other: true", "nexo", "off"));
        assertEquals("sources:\n  providers:\n    nexo: off",
                SourceSettings.withProvider("sources:", "nexo", "off"));
    }

    @Test
    void invalidProviderInputIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> SourceSettings.withProvider(DEFAULT, "nexo", "maybe"));
        assertThrows(IllegalArgumentException.class, () -> SourceSettings.withProvider(DEFAULT, "../x", "off"));
    }

    @Test
    void modesAndCycle() {
        String text = "sources:\n  providers:\n    a: true\n    b: false\n    c: none\n    d: generated\n";
        assertEquals("auto", SourceSettings.providerMode(text, "a"));
        assertEquals("off", SourceSettings.providerMode(text, "b"));
        assertEquals("off", SourceSettings.providerMode(text, "c"));
        assertEquals("generated", SourceSettings.providerMode(text, "d"));
        assertEquals("auto", SourceSettings.providerMode(text, "missing"));
        assertEquals("generated", SourceSettings.next("auto"));
        assertEquals("contents", SourceSettings.next("generated"));
        assertEquals("off", SourceSettings.next("contents"));
        assertEquals("auto", SourceSettings.next("off"));
    }

    @Test
    void datapacksReadAndEdit() {
        String changed = SourceSettings.withDatapacks(DEFAULT, false);
        assertEquals(DEFAULT.replace("datapacks: true", "datapacks: false"), changed);
        assertTrue(SourceSettings.datapacks(DEFAULT));
        assertFalse(SourceSettings.datapacks(changed));
        assertTrue(SourceSettings.datapacks("other: true\n"));
        assertFalse(SourceSettings.datapacks("sources:\n  datapacks: off # comment\n"));
        assertEquals("sources:\n  providers: {}\n  datapacks: false\n",
                SourceSettings.withDatapacks("sources:\n  providers: {}\n", false));
    }

    @Test
    void otherSectionIsNeverEdited() {
        String text = "other:\n  providers:\n    nexo: auto\nsources:\n  datapacks: true\n";
        assertEquals("other:\n  providers:\n    nexo: auto\nsources:\n  providers:\n    nexo: off\n  datapacks: true\n",
                SourceSettings.withProvider(text, "nexo", "off"));
        assertEquals("auto", SourceSettings.providerMode(text, "nexo"));
    }

    @Test
    void menuActions() {
        assertEquals(9, MenuAction.values().length);
        EnumSet<MenuAction> running = EnumSet.of(MenuAction.SCAN, MenuAction.CONVERT, MenuAction.DEPLOY, MenuAction.ROLLBACK);
        for (MenuAction action : MenuAction.values()) {
            assertFalse(action.label().isBlank());
            assertEquals(running.contains(action), action.longRunning());
        }
    }
}
