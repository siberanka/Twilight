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
    void nativeTranslationSeesOnlyTheValidatedRuntimeIdAndRestoresThePacketEvenIfItThrows() {
        var packet = new org.cloudburstmc.protocol.bedrock.packet.InventoryTransactionPacket();
        packet.setRuntimeEntityId(17);
        assertThrows(IllegalArgumentException.class, () ->
                ModelInteractions.translateWithTarget(17, 23, packet::setRuntimeEntityId, () -> {
                    assertEquals(23, packet.getRuntimeEntityId());
                    throw new IllegalArgumentException();
                }));
        assertEquals(17, packet.getRuntimeEntityId());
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
