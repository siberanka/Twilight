/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.geyser;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ContentGenerationsTest {
    @Test void candidatesAndSessions() {
        ContentGenerations<String> content = new ContentGenerations<>("none");
        Object old = new Object();
        Object fresh = new Object();
        assertEquals("none", content.active());
        content.define("first");
        assertEquals("first", content.active());
        content.pin(old);
        content.define("discarded");
        assertEquals("first", content.active());
        content.rollback();
        content.commit();
        assertEquals("first", content.active());
        content.define("second");
        content.commit();
        content.define("third");
        content.commit();
        content.pin(fresh);
        assertEquals("first", content.of(old));
        assertEquals("third", content.of(fresh));
        content.forget(old);
        assertEquals("third", content.of(old));
        content.clear();
        assertEquals("none", content.active());
        assertEquals("none", content.of(fresh));
    }
}
