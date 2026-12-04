/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import org.cloudburstmc.math.vector.Vector3d;
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.Hand;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundAttackPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundInteractPacket;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ModelInteractionsTest {
    private final ModelWire.Target bone = new ModelWire.Target(5, UUID.randomUUID());
    private final ModelWire.Target hitbox = new ModelWire.Target(7, UUID.randomUUID());
    private final ModelWire.Target base = new ModelWire.Target(9, UUID.randomUUID());
    private final ModelInteractions.Source display = new ModelInteractions.Source(bone, true);

    private ModelInteractions.ScopedTarget lookup(String scope, String provider, java.util.Set<Integer> bones,
                                                  ModelWire.Target base) {
        return ModelInteractions.findTarget(scope, display, provider, hitbox.uuid(), hitbox.javaId(), bones, base);
    }

    @Test
    void replacedTranslatorRegistrationIsDetectedAndDoesNotOverwriteTheNewOwner() {
        Object vanilla = new Object(), firstWrapper = new Object(), replacement = new Object(), latestWrapper = new Object();
        var registry = new java.util.concurrent.atomic.AtomicReference<>(vanilla);
        var first = ModelInteractions.Registration.replace(registry::get, registry::set, vanilla, firstWrapper);
        assertTrue(first.installed().getAsBoolean());
        registry.set(replacement);
        assertFalse(first.installed().getAsBoolean());
        first.restore().run();
        assertSame(replacement, registry.get());
        var latest = ModelInteractions.Registration.replace(registry::get, registry::set, replacement, latestWrapper);
        assertTrue(latest.installed().getAsBoolean());
        latest.restore().run();
        assertSame(replacement, registry.get());
    }

    @Test
    void exactBaseAndCloudPivotIdsUseTheModelRelayButOtherEntitiesDoNot() {
        var pivot = new ModelWire.Target(32, UUID.randomUUID());
        var installed = java.util.List.of(pivot);
        for (var owned : java.util.List.of(base, pivot)) {
            var source = new ModelInteractions.Source(owned, false);
            var route = ModelInteractions.findTarget("sky", source, "modelengine", hitbox.uuid(),
                    hitbox.javaId(), java.util.Set.of(), base, installed);
            assertNotNull(route);
            assertEquals(hitbox, route.destination(false, source));
            assertEquals(hitbox, route.destination(true, source));
            var packet = new ServerboundAttackPacket(owned.javaId());
            assertEquals(new ServerboundAttackPacket(hitbox.javaId()),
                    ModelInteractions.retargetPacket(packet, owned, route, route, hitbox));
        }
        var reused = new ModelInteractions.Source(new ModelWire.Target(pivot.javaId(), UUID.randomUUID()), false);
        assertNull(ModelInteractions.findTarget("sky", reused, "modelengine", hitbox.uuid(),
                hitbox.javaId(), java.util.Set.of(), base, installed));
        var stale = new ModelInteractions.Source(new ModelWire.Target(pivot.javaId() + 1, pivot.uuid()), false);
        assertNull(ModelInteractions.findTarget("sky", stale, "modelengine", hitbox.uuid(),
                hitbox.javaId(), java.util.Set.of(), base, installed));
    }

    @Test
    void p5gDirectBoneAttackAndInteractUseTheNativeJavaRelay() {
        var click = new ModelWire.Target(41, UUID.randomUUID());
        var carrier = new ModelWire.Target(65, UUID.randomUUID());
        var source = new ModelInteractions.Source(click, true);
        var route = ModelInteractions.findTarget("", source, "modelengine", carrier.uuid(), carrier.javaId(),
                java.util.Set.of(click.javaId()), new ModelWire.Target(39, UUID.randomUUID()));
        var attack = new ServerboundAttackPacket(click.javaId());
        assertEquals(new ServerboundAttackPacket(carrier.javaId()), ModelInteractions.retargetPacket(attack, click, route, route, carrier));
        var interact = new ServerboundInteractPacket(click.javaId(), Hand.MAIN_HAND, Vector3d.ZERO, false);
        var delta = Vector3d.from(0.1, 0.2, 0.3);
        assertEquals(interact.withEntityId(carrier.javaId()).withLocation(delta),
                ModelInteractions.retargetPacket(interact, click, route, route, carrier, delta));
    }

    @Test
    void traceKeepsTheLastEightSourcesWithTheirLinkAndBox() {
        var trace = new ModelClickTrace();
        assertTrue(trace.report().isEmpty());
        for (int id = 1; id <= 10; id++) {
            trace.add(String.class, Hand.MAIN_HAND, id, ModelClickTrace.Link.LINKED, 0.6f, 1.95f);
        }
        var lines = trace.report();
        assertEquals(8, lines.size());
        assertTrue(lines.getFirst().contains("String MAIN_HAND javaId=3 LINKED Bedrock width=0.6 height=1.95"));
        assertTrue(lines.getLast().contains("javaId=10 "));
    }

    @Test
    void diagnosticsIncludeEveryOutcome() {
        var counters = new ModelInteractions.Counters();
        for (var outcome : ModelInteractions.Outcome.values()) counters.count(outcome);
        String report = counters.report(false);
        assertTrue(report.contains("translator unavailable"));
        for (var outcome : ModelInteractions.Outcome.values()) assertTrue(report.contains(outcome.label + "=1"));
    }

    @Test
    void aMarkedBoneAttackTargetsTheNativeHitbox() {
        var route = lookup("sky", "modelengine", java.util.Set.of(bone.javaId()), base);
        var packet = new ServerboundAttackPacket(bone.javaId());
        var result = assertInstanceOf(ServerboundAttackPacket.class,
                ModelInteractions.retargetPacket(packet, bone, route, route, route.destination(true)));
        assertEquals(hitbox.javaId(), result.getEntityId());
        assertEquals(bone.javaId(), packet.getEntityId());
    }

    @Test
    void theUncachedTargetFallbackKeepsTheInteractionPayload() {
        var route = lookup("sky", "modelengine", java.util.Set.of(bone.javaId()), base);
        var packet = new ServerboundInteractPacket(bone.javaId(), Hand.OFF_HAND, Vector3d.from(0.2, 0.8, 0.1), true);
        assertEquals(packet.withEntityId(base.javaId()),
                ModelInteractions.retargetPacket(packet, bone, route, route, route.destination(false)));
    }

    @Test
    void aMissingHitboxUsesTheBukkitBaseWhenAvailableAndTheNativeRelayForDummies() {
        var bones = java.util.Set.of(bone.javaId());
        assertEquals(base, lookup("sky", "modelengine", bones, base).destination(false));
        var dummy = lookup("sky", "modelengine", bones, null);
        assertEquals(hitbox, dummy.destination(false));
        assertEquals(hitbox, dummy.destination(true));
    }

    @Test
    void absentAndUnrelatedBoneLinksDoNotResolve() {
        assertNull(lookup("sky", "modelengine", java.util.Set.of(88), base));
        assertNull(lookup("sky", "bettermodel", java.util.Set.of(bone.javaId()), base));
        assertNull(lookup(null, "modelengine", java.util.Set.of(bone.javaId()), base));
        assertNull(ModelInteractions.findTarget("sky", new ModelInteractions.Source(bone, false), "modelengine",
                hitbox.uuid(), hitbox.javaId(), java.util.Set.of(bone.javaId()), base));
    }

    @Test
    void existingHitboxClicksKeepTheirNativeTarget() {
        var source = new ModelInteractions.Source(hitbox, false);
        var route = ModelInteractions.findTarget("sky", source, "modelengine", hitbox.uuid(), hitbox.javaId(),
                java.util.Set.of(bone.javaId()), base);
        assertEquals(hitbox, route.destination(true));
    }

    @Test
    void queuedPacketsRequireTheSameBoneLinkAndBackend() {
        var bones = java.util.Set.of(bone.javaId());
        var route = lookup("sky", "modelengine", bones, base);
        var packet = new ServerboundAttackPacket(bone.javaId());
        assertSame(packet, ModelInteractions.retargetPacket(packet, bone, route,
                lookup("sky", "modelengine", java.util.Set.of(), base), hitbox));
        assertSame(packet, ModelInteractions.retargetPacket(packet, bone, route,
                lookup("other", "modelengine", bones, base), hitbox));
        var otherPacket = new ServerboundAttackPacket(bone.javaId() + 1);
        assertSame(otherPacket, ModelInteractions.retargetPacket(otherPacket, bone, route, route, hitbox));
    }
}
