/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import com.siberanka.twilight.geyser.TranslatorChain;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelSeatChainTest {
    private static final Object IK = new Object();

    private static final class Link implements TranslatorChain.Link {
        private Object original;

        @Override public Object next() {
            return original;
        }
    }

    @Test
    void bothInstallOrdersRemainDiscoverableOnSameTranslatorReload() {
        Object translator = new Object();
        Link seats = new Link();
        Link names = new Link();
        seats.original = translator;
        names.original = seats;
        assertTrue(TranslatorChain.installed(names, seats));
        assertTrue(TranslatorChain.installed(names, names));
        names.original = translator;
        seats.original = names;
        assertTrue(TranslatorChain.installed(seats, names));
        assertTrue(TranslatorChain.installed(seats, seats));
    }

    @Test
    void rebuiltTranslatorCanReceiveBothHooksAgain() {
        Object rebuilt = new Object();
        Link seats = new Link();
        Link names = new Link();
        seats.original = new Object();
        names.original = seats;
        assertFalse(TranslatorChain.installed(rebuilt, seats));
        seats.original = rebuilt;
        assertFalse(TranslatorChain.installed(seats, names));
        names.original = seats;
        assertTrue(TranslatorChain.installed(names, seats));
        assertTrue(TranslatorChain.installed(names, names));
    }

    @Test
    void closedInnerHookRemainsDiscoverableAfterReplacement() {
        Object translator = new Object();
        Link closed = new Link();
        Link outer = new Link();
        Link replacement = new Link();
        closed.original = translator;
        outer.original = closed;
        replacement.original = outer;
        assertTrue(TranslatorChain.installed(replacement, closed));
        assertTrue(TranslatorChain.installed(replacement, outer));
        assertTrue(TranslatorChain.installed(replacement, replacement));
    }

    @Test
    void locationModelWithoutIkFieldKeepsExistingSnapshot() {
        var location = new ModelEngineSource.LocationModel(UUID.fromString("00000000-0000-0000-0000-000000000001"),
                new Modeled(new NoBehavior()), new Object());
        assertNull(location.snapshot().unsupported());
    }

    @Test
    void missingBehaviorMethodDoesNotTriggerFallback() {
        assertNull(ModelEngineSource.snapshot(new Modeled(new NoBehavior()), null, IK).unsupported());
    }

    @Test
    void throwingBehaviorMethodDoesNotTriggerFallback() {
        assertNull(ModelEngineSource.snapshot(new Modeled(new ThrowingBehavior()), null, IK).unsupported());
    }

    public record Modeled(Object bone) {
        public Map<String, Model> getModels() {
            return Map.of("model", new Model(bone));
        }
    }

    public record Model(Object bone) {
        public Blueprint getBlueprint() {
            return new Blueprint();
        }

        public Map<String, Object> getBones() {
            return Map.of("bone", bone);
        }
    }

    public static final class Blueprint {
        public String getName() {
            return "model";
        }
    }

    public static final class NoBehavior {
        public String getBoneId() {
            return "bone";
        }
    }

    public static final class ThrowingBehavior {
        public String getBoneId() {
            return "bone";
        }

        public boolean hasBoneBehavior(Object behavior) {
            throw new IllegalStateException("unavailable");
        }
    }
}
