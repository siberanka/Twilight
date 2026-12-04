/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import org.cloudburstmc.math.vector.Vector3d;
import org.cloudburstmc.protocol.bedrock.data.inventory.transaction.InventoryTransactionType;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;
import org.cloudburstmc.protocol.bedrock.packet.InteractPacket;
import org.cloudburstmc.protocol.bedrock.packet.InventoryTransactionPacket;
import org.geysermc.geyser.registry.Registries;
import org.geysermc.geyser.session.GeyserSession;
import org.geysermc.geyser.translator.protocol.PacketTranslator;
import org.geysermc.mcprotocollib.network.event.session.PacketSendingEvent;
import org.geysermc.mcprotocollib.network.event.session.SessionAdapter;
import org.geysermc.mcprotocollib.network.packet.Packet;
import org.geysermc.mcprotocollib.protocol.data.game.entity.type.EntityType;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundAttackPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundInteractPacket;

import com.siberanka.twilight.integration.display.GeyserDisplayBridge;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import java.util.function.ToLongFunction;

/** Resolves the model carrier before Geyser translates an entity interaction. */
final class ModelInteractions {
    record Source(ModelWire.Target entity, boolean bone) {}
    record ScopedTarget(String scope, ModelWire.Target hitbox, ModelWire.Target base) {
        ModelWire.Target destination(boolean tracksHitbox) {
            return tracksHitbox || base == null ? hitbox : base;
        }
    }

    private final BiFunction<GeyserSession, Source, ScopedTarget> markedTarget;
    private Runnable restoreTransaction;
    private Runnable restoreInteract;
    private boolean closed;

    ModelInteractions(BiFunction<GeyserSession, Source, ScopedTarget> markedTarget) {
        this.markedTarget = markedTarget;
    }

    synchronized void install() {
        if (closed) return;
        if (restoreTransaction == null) restoreTransaction = wrap(InventoryTransactionPacket.class,
                packet -> packet.getTransactionType() == InventoryTransactionType.ITEM_USE_ON_ENTITY
                        && (packet.getActionType() == 0 || packet.getActionType() == 1),
                InventoryTransactionPacket::getRuntimeEntityId);
        if (restoreInteract == null) restoreInteract = wrap(InteractPacket.class,
                packet -> packet.getAction() == InteractPacket.Action.INTERACT
                        || packet.getAction() == InteractPacket.Action.DAMAGE,
                InteractPacket::getRuntimeEntityId);
    }

    private <P extends BedrockPacket> Runnable wrap(Class<P> type, Predicate<P> eligible,
                                                    ToLongFunction<P> id) {
        var registry = Registries.BEDROCK_PACKET_TRANSLATORS;
        @SuppressWarnings("unchecked")
        var original = (PacketTranslator<P>) registry.get(type);
        if (original == null) return null;
        var wrapper = new PacketTranslator<P>() {
            @Override public void translate(GeyserSession session, P packet) {
                if (!eligible.test(packet) || !retarget(session, id.applyAsLong(packet),
                        packet instanceof InventoryTransactionPacket, () -> original.translate(session, packet))) {
                    original.translate(session, packet);
                }
            }
        };
        registry.register(type, wrapper);
        return () -> {
            if (registry.get(type) == wrapper) registry.register(type, original);
        };
    }

    private boolean retarget(GeyserSession session, long id, boolean hasClickPosition, Runnable translate) {
        if (!session.getTickEventLoop().inEventLoop() || session.isClosed()) return false;
        var cache = session.getEntityCache();
        var carrier = cache.getEntityByGeyserId(id);
        if (carrier == null || carrier.getSession() != session || carrier.uuid() == null || !carrier.isValid()
                || carrier.javaId() < 0 || cache.getEntityByJavaId(carrier.javaId()) != carrier) return false;
        boolean bone = carrier.getEntityType() == EntityType.ITEM_DISPLAY;
        var source = new Source(new ModelWire.Target(carrier.javaId(), carrier.uuid()), bone);
        ScopedTarget route = markedTarget.apply(session, source);
        if (route == null) return false;
        var hitbox = cache.getEntityByJavaId(route.hitbox().javaId());
        if (hitbox != null && (!hitbox.isValid() || hitbox.getSession() != session
                || !route.hitbox().uuid().equals(hitbox.uuid()))) return false;
        if (bone && !GeyserDisplayBridge.canTargetModelBone(carrier, hitbox != null)) return false;
        ModelWire.Target destination = route.destination(hitbox != null);
        if (destination.javaId() == source.entity().javaId()) return false;
        var target = cache.getEntityByJavaId(destination.javaId());
        if (target != null && (!target.isValid() || target.getSession() != session
                || !destination.uuid().equals(target.uuid()))) return false;
        Vector3d positionDelta = !hasClickPosition || target == null ? null
                : carrier.bedrockPosition().sub(target.bedrockPosition()).toDouble();
        var downstream = session.getDownstream();
        if (downstream == null) return false;
        var connection = downstream.getSession();
        var channel = connection.getChannel();
        if (channel == null || !channel.isActive()) return false;

        // MCProtocolLib writes on the downstream channel loop. Bracket the original
        // translator's writes on that loop so packet order and Geyser's checks stay intact.
        var loop = channel.eventLoop();
        var listener = new SessionAdapter() {
            @Override public void packetSending(PacketSendingEvent event) {
                if (event.isCancelled()) return;
                var packet = event.getPacket();
                var replacement = retargetPacket(packet, source.entity(), route, markedTarget.apply(session, source),
                        destination, positionDelta);
                if (replacement != packet) event.setPacket(replacement);
            }
        };
        onLoop(loop, () -> connection.addListener(listener));
        try {
            translate.run();
        } finally {
            onLoop(loop, () -> connection.removeListener(listener));
        }
        return true;
    }

    static ScopedTarget findTarget(String scope, Source source, String provider, UUID hitboxUuid, Integer hitboxId,
                                   Set<Integer> bones, ModelWire.Target base) {
        if (scope == null || !"modelengine".equals(provider) || hitboxId == null || hitboxId < 0) return null;
        var hitbox = new ModelWire.Target(hitboxId, hitboxUuid);
        if (source.bone() ? !bones.contains(source.entity().javaId()) : !hitbox.equals(source.entity())) return null;
        return new ScopedTarget(scope, hitbox, base);
    }

    static Packet retargetPacket(Packet packet, ModelWire.Target source, ScopedTarget expected, ScopedTarget current,
                                 ModelWire.Target destination, Vector3d positionDelta) {
        if (expected == null || !expected.equals(current)) return packet;
        if (packet instanceof ServerboundAttackPacket attack && attack.getEntityId() == source.javaId()) {
            return attack.withEntityId(destination.javaId());
        }
        if (packet instanceof ServerboundInteractPacket interact && interact.getEntityId() == source.javaId()) {
            var translated = interact.withEntityId(destination.javaId());
            return positionDelta == null ? translated : translated.withLocation(interact.getLocation().add(positionDelta));
        }
        return packet;
    }

    private static void onLoop(io.netty.channel.EventLoop loop, Runnable action) {
        if (loop.inEventLoop()) action.run();
        else loop.execute(action);
    }

    synchronized void close() {
        closed = true;
        if (restoreInteract != null) restoreInteract.run();
        if (restoreTransaction != null) restoreTransaction.run();
    }
}

