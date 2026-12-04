package com.siberanka.twilight.integration.model;

import com.siberanka.twilight.protocol.PackChannel;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ModelWireTest {
    static final PackChannel.Key KEY = PackChannel.Key.derive("a-shared-secret-of-sufficient-length");
    static final PackChannel.Key OTHER = PackChannel.Key.derive("another-shared-secret-of-length-16");
    final UUID uuid = UUID.randomUUID();

    @Test
    void signedStatementsRequirePositiveUnixTimeWithinTheClockWindow() {
        long now = 1_000_000;
        for (long invalid : new long[]{0, -1, Long.MIN_VALUE, now - PackChannel.MAX_AGE_MILLIS - 1,
                now + PackChannel.MAX_AGE_MILLIS + 1}) {
            assertNull(PackChannel.read(PackChannel.viewers(KEY, invalid, List.of()), List.of(KEY), now));
        }
        for (long valid : new long[]{now - PackChannel.MAX_AGE_MILLIS, now + PackChannel.MAX_AGE_MILLIS}) {
            assertInstanceOf(PackChannel.Viewers.class,
                    PackChannel.read(PackChannel.viewers(KEY, valid, List.of()), List.of(KEY), now));
        }
    }

    List<ModelWire.Op> sample() {
        return List.of(new ModelWire.Reset(),
                new ModelWire.Mark(uuid, 17, "twilight:m_abcdef0123", "modelengine", "bear_black", new ModelFrame(Map.of("twilight:a0", 5, "twilight:hx", -12.5f), 1.5f, 0.6f, 1.9f)),
                new ModelWire.Frame(uuid, 17, false, true, 2f, 1f, 3f, Map.of("twilight:b0", Integer.MAX_VALUE)),
                new ModelWire.Frame(uuid, 17, true, false, 0, 0, 0, Map.of()),
                new ModelWire.Bones(uuid, Set.of(4, 5, 6)),
                new ModelWire.Unmark(uuid, 17), new ModelWire.Forget(uuid), new ModelWire.Reveal(uuid));
    }

    @Test
    void roundTrip() {
        var ops = ModelWire.decode(ModelWire.encode(sample(), 24_000));
        assertEquals(sample().size(), ops.size());
        var mark = (ModelWire.Mark) ops.get(1);
        assertEquals("twilight:m_abcdef0123", mark.modelId());
        assertEquals(17, mark.javaId());
        assertEquals(-12.5f, mark.frame().values().get("twilight:hx").floatValue());
        assertEquals(5, mark.frame().values().get("twilight:a0").intValue());
        assertInstanceOf(Integer.class, mark.frame().values().get("twilight:a0"));
        assertInstanceOf(Float.class, mark.frame().values().get("twilight:hx"));
        var frame = (ModelWire.Frame) ops.get(2);
        assertTrue(frame.body());
        assertEquals(3f, frame.height());
        assertEquals(Integer.MAX_VALUE, frame.values().get("twilight:b0").intValue());
        assertEquals(Set.of(4, 5, 6), ((ModelWire.Bones) ops.get(4)).ids());
    }

    @Test
    void roundTripsTheBukkitBaseWithLegacyAndNewMarksInTheSameBatch() {
        var legacy = new ModelWire.Mark(uuid, 7, "twilight:m_bear", "modelengine", "bear",
                new ModelFrame(Map.of(), 1, 1, 1));
        byte[] oldPeer = ModelWire.encode(List.of(legacy), 1000);
        assertEquals(1, oldPeer[0]);
        assertEquals(List.of(legacy), ModelWire.decode(oldPeer));

        var base = new ModelWire.Target(8, UUID.randomUUID());
        var display = new ModelWire.Mark(UUID.randomUUID(), 9, ModelWire.INTERACTION, "modelengine", "bear",
                legacy.frame(), base);
        byte[] newPeer = ModelWire.encode(List.of(legacy, display), 1000);
        assertEquals(2, newPeer[0]);
        assertEquals(List.of(legacy, display), ModelWire.decode(newPeer));
        for (int cut = 0; cut < newPeer.length; cut++) {
            assertNull(ModelWire.decode(java.util.Arrays.copyOf(newPeer, cut)), "truncated at " + cut);
        }
    }

    @Test
    void rejectsEveryTruncation() {
        byte[] body = ModelWire.encode(sample(), 24_000);
        for (int cut = 0; cut < body.length; cut++) {
            assertNull(ModelWire.decode(java.util.Arrays.copyOf(body, cut)), "truncated at " + cut);
        }
    }

    @Test
    void rejectsTrailingBytesUnknownOpsAndRevisions() {
        byte[] body = ModelWire.encode(List.of(new ModelWire.Reveal(uuid)), 1000);
        assertNotNull(ModelWire.decode(body));
        assertNull(ModelWire.decode(java.util.Arrays.copyOf(body, body.length + 1)));
        byte[] unknown = body.clone();
        unknown[3] = 99;
        assertNull(ModelWire.decode(unknown));
        byte[] revision = body.clone();
        revision[0] = 3;
        assertNull(ModelWire.decode(revision));
        byte[] zero = body.clone();
        zero[1] = 0;
        zero[2] = 0;
        assertNull(ModelWire.decode(zero), "an empty operation list is not a message");
        assertNull(ModelWire.decode(null));
        assertNull(ModelWire.decode(new byte[0]));
    }

    @Test
    void rejectsNonFiniteAndHostileValues() {
        byte[] ok = ModelWire.encode(List.of(new ModelWire.Mark(uuid, 1, "twilight:m_x", "p", "k", new ModelFrame(Map.of(), 1f, 1f, 1f))), 1000);
        byte[] nan = ok.clone();
        int scaleAt = 1 + 2 + 1 + 16 + 4 + (1 + 12) + (1 + 1) + (1 + 1);
        nan[scaleAt] = 0x7f;
        nan[scaleAt + 1] = (byte) 0xc0;
        nan[scaleAt + 2] = 0;
        nan[scaleAt + 3] = 0;
        assertNull(ModelWire.decode(nan));
        byte[] control = ModelWire.encode(List.of(new ModelWire.Mark(uuid, 1, "twilight:m_x\n", "p", "k", new ModelFrame(Map.of(), 1f, 1f, 1f))), 1000);
        assertNull(ModelWire.decode(control), "control characters in an id");
    }

    @Test
    void encoderEnforcesBounds() {
        assertThrows(IllegalArgumentException.class, () -> ModelWire.encode(List.of(), 1000));
        List<ModelWire.Op> many = new ArrayList<>();
        for (int i = 0; i < ModelWire.MAX_OPS + 1; i++) many.add(new ModelWire.Reveal(uuid));
        assertThrows(IllegalArgumentException.class, () -> ModelWire.encode(many, 100_000));
        assertThrows(IllegalArgumentException.class, () -> ModelWire.encode(sample(), 20));
        assertThrows(IllegalArgumentException.class, () -> ModelWire.encode(List.of(new ModelWire.Mark(uuid, 1, "x".repeat(65), "p", "k", new ModelFrame(Map.of(), 1f, 1f, 1f))), 1000));
    }

    // ---- the signed channel ----

    @Test
    void signedStateIsAcceptedOnlyWithTheKeyAndWhenFresh() {
        long now = 1_000_000_000L;
        byte[] body = ModelWire.encodeState(now - 500, 17, sample(), 24_000);
        byte[] message = PackChannel.modelState(KEY, now, body);
        assertTrue(message.length <= PackChannel.MAX_MESSAGE);
        var state = (PackChannel.ModelState) PackChannel.read(message, List.of(KEY), now);
        assertArrayEquals(body, state.body());
        var publisher = ModelWire.decodeState(state.body());
        assertEquals(now - 500, publisher.epoch());
        assertEquals(17, publisher.revision());
        assertEquals(sample().size(), publisher.ops().size());
        assertNull(PackChannel.read(message, List.of(OTHER), now), "wrong secret");
        assertNull(PackChannel.read(message, List.of(KEY), now + PackChannel.MAX_AGE_MILLIS + 1), "stale (replay)");
        assertNotNull(PackChannel.read(message, List.of(OTHER, KEY), now), "any configured secret");
        for (int i = 0; i < message.length; i += 7) {
            byte[] tampered = message.clone();
            tampered[i] ^= 0x40;
            assertNull(PackChannel.read(tampered, List.of(KEY), now), "tampered at " + i);
        }
        assertNull(PackChannel.read(java.util.Arrays.copyOf(message, message.length - 1), List.of(KEY), now));
        assertNull(PackChannel.read(java.util.Arrays.copyOf(message, 10), List.of(KEY), now));
    }

    @Test
    void stateBodyBoundsAreEnforced() {
        assertThrows(IllegalArgumentException.class, () -> PackChannel.modelState(KEY, 1, new byte[0]));
        assertThrows(IllegalArgumentException.class, () -> PackChannel.modelState(KEY, 1, new byte[PackChannel.MAX_MODEL_BODY + 1]));
        byte[] max = PackChannel.modelState(KEY, 1, new byte[PackChannel.MAX_MODEL_BODY]);
        assertTrue(max.length <= PackChannel.MAX_MESSAGE, "the largest body still fits every message limit");
    }

    @Test
    void readyAndViewersRoundTripAndReject() {
        long now = 5_000_000L;
        List<String> ids = List.of("twilight:m_0000000001", "twilight:m_0000000002");
        var ready = (PackChannel.ModelReady) PackChannel.read(PackChannel.modelReady(KEY, now, true, ids), List.of(KEY), now);
        assertTrue(ready.reset());
        assertEquals(ids, ready.ids());
        assertThrows(IllegalArgumentException.class, () -> PackChannel.modelReady(KEY, now, false, List.of("has space")));
        assertThrows(IllegalArgumentException.class, () -> PackChannel.modelReady(KEY, now, false, java.util.Collections.nCopies(PackChannel.MAX_READY_IDS + 1, "a:b")));
        List<UUID> players = List.of(UUID.randomUUID(), UUID.randomUUID());
        var viewers = (PackChannel.Viewers) PackChannel.read(PackChannel.viewers(KEY, now, players), List.of(KEY), now);
        assertEquals(players, viewers.players());
        var none = (PackChannel.Viewers) PackChannel.read(PackChannel.viewers(KEY, now, List.of()), List.of(KEY), now);
        assertTrue(none.players().isEmpty(), "an empty list is how the proxy says nobody can see models");
        assertNull(PackChannel.read(PackChannel.viewers(KEY, now, players), List.of(OTHER), now));
        assertNull(PackChannel.read(PackChannel.modelReady(KEY, now, false, ids), List.of(KEY), now + 10 * PackChannel.MAX_AGE_MILLIS));
    }

    @Test
    void entityModelCapabilityDoesNotDisturbTheVersion() {
        int flags = PackChannel.withVersion(PackChannel.ITEM_DISPLAYS | PackChannel.ENTITY_MODELS, 10200);
        assertEquals(10200, PackChannel.versionOf(flags));
        assertEquals(PackChannel.ITEM_DISPLAYS | PackChannel.ENTITY_MODELS, flags & 0xff);
    }
}
