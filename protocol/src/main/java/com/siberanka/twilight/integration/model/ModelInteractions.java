/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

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
import java.util.function.ObjLongConsumer;
import java.util.function.BooleanSupplier;
import java.util.concurrent.atomic.AtomicLongArray;

/** Resolves the model carrier before Geyser translates an entity interaction. */
final class ModelInteractions {
    record Source(ModelWire.Target entity, boolean bone) {}
    record ScopedTarget(String scope, ModelWire.Target hitbox, ModelWire.Target base) {
        ModelWire.Target destination(boolean tracksHitbox) {
            return tracksHitbox || base == null ? hitbox : base;
        }
    }

    private final BiFunction<GeyserSession, Source, ScopedTarget> markedTarget;
    enum Outcome {
        SEEN("seen"), ROUTED("routed"), NATIVE("native"), NO_MARK("no mark"), STALE("stale"),
        WRONG_SESSION("wrong session"), BONE_NOT_LINKED("bone not linked"), NOT_EXPOSED("not exposed"),
        CHANNEL_INACTIVE("channel inactive");
        final String label;
        Outcome(String label) { this.label = label; }
    }

    record Registration(BooleanSupplier installed, Runnable restore) {
        static <T> Registration replace(java.util.function.Supplier<T> current, java.util.function.Consumer<T> register,
                                        T original, T wrapper) {
            register.accept(wrapper);
            return new Registration(() -> current.get() == wrapper, () -> {
                if (current.get() == wrapper) register.accept(original);
            });
        }
    }

    static final class Counters {
        private final AtomicLongArray counts = new AtomicLongArray(Outcome.values().length);

        void count(Outcome outcome) {
            counts.incrementAndGet(outcome.ordinal());
        }

        String report(boolean installed) {
            var line = new StringBuilder("  Model interactions translator ").append(installed ? "installed" : "unavailable");
            for (Outcome outcome : Outcome.values()) {
                line.append("; ").append(outcome.label).append('=').append(counts.get(outcome.ordinal()));
            }
            return line.toString();
        }
    }

    private Registration transaction, interact;
    private final Counters counters = new Counters();
    private boolean closed;

    ModelInteractions(BiFunction<GeyserSession, Source, ScopedTarget> markedTarget) {
        this.markedTarget = markedTarget;
    }

    synchronized void install() {
        if (closed) return;
        if (transaction == null || !transaction.installed().getAsBoolean()) {
            transaction = wrap(InventoryTransactionPacket.class,
                    packet -> packet.getTransactionType() == InventoryTransactionType.ITEM_USE_ON_ENTITY
                            && (packet.getActionType() == 0 || packet.getActionType() == 1),
                    InventoryTransactionPacket::getRuntimeEntityId, InventoryTransactionPacket::setRuntimeEntityId);
        }
        if (interact == null || !interact.installed().getAsBoolean()) {
            interact = wrap(InteractPacket.class,
                    packet -> packet.getAction() == InteractPacket.Action.INTERACT
                            || packet.getAction() == InteractPacket.Action.DAMAGE,
                    InteractPacket::getRuntimeEntityId, InteractPacket::setRuntimeEntityId);
        }
    }

    synchronized boolean installed() {
        return transaction != null && transaction.installed().getAsBoolean()
                && interact != null && interact.installed().getAsBoolean();
    }

    void count(Outcome outcome) {
        counters.count(outcome);
    }

    String report() {
        return counters.report(installed());
    }

    private boolean rejected(Outcome outcome) {
        count(outcome);
        return false;
    }

    private <P extends BedrockPacket> Registration wrap(Class<P> type, Predicate<P> eligible,
                                                        ToLongFunction<P> id, ObjLongConsumer<P> setId) {
        var registry = Registries.BEDROCK_PACKET_TRANSLATORS;
        @SuppressWarnings("unchecked")
        var original = (PacketTranslator<P>) registry.get(type);
        if (original == null) return null;
        var wrapper = new PacketTranslator<P>() {
            @Override public void translate(GeyserSession session, P packet) {
                if (!eligible.test(packet)) {
                    original.translate(session, packet);
                } else if (session.getTickEventLoop().inEventLoop()) {
                    translateInteraction(session, packet);
                } else {
                    session.executeInEventLoop(() -> translateInteraction(session, packet));
                }
            }

            private void translateInteraction(GeyserSession session, P packet) {
                long originalId = id.applyAsLong(packet);
                if (!retarget(session, originalId, packet, setId, original)) {
                    original.translate(session, packet);
                }
            }
        };
        return Registration.replace(() -> registry.get(type), translator -> registry.register(type, translator), original, wrapper);
    }

    private <P extends BedrockPacket> boolean retarget(GeyserSession session, long id, P input,
                                                      ObjLongConsumer<P> setId, PacketTranslator<P> original) {
        count(Outcome.SEEN);
        if (session.isClosed()) return rejected(Outcome.WRONG_SESSION);
        var cache = session.getEntityCache();
        var carrier = cache.getEntityByGeyserId(id);
        if (carrier == null) return rejected(Outcome.STALE);
        if (carrier.getSession() != session) return rejected(Outcome.WRONG_SESSION);
        if (carrier.uuid() == null || !carrier.isValid() || carrier.javaId() < 0
                || cache.getEntityByJavaId(carrier.javaId()) != carrier) return rejected(Outcome.STALE);
        boolean bone = carrier.getEntityType() == EntityType.ITEM_DISPLAY;
        var source = new Source(new ModelWire.Target(carrier.javaId(), carrier.uuid()), bone);
        ScopedTarget route = markedTarget.apply(session, source);
        if (route == null) return false;
        var hitbox = cache.getEntityByJavaId(route.hitbox().javaId());
        if (hitbox != null && hitbox.getSession() != session) return rejected(Outcome.WRONG_SESSION);
        if (hitbox != null && (!hitbox.isValid() || !route.hitbox().uuid().equals(hitbox.uuid()))) return rejected(Outcome.STALE);
        if (bone && !GeyserDisplayBridge.canTargetModelBone(carrier, hitbox != null)) return rejected(Outcome.NOT_EXPOSED);
        ModelWire.Target destination = route.destination(hitbox != null);
        if (destination.javaId() == source.entity().javaId()) return rejected(Outcome.NATIVE);
        var target = cache.getEntityByJavaId(destination.javaId());
        if (target != null && target.getSession() != session) return rejected(Outcome.WRONG_SESSION);
        if (target != null && (!target.isValid() || !destination.uuid().equals(target.uuid()))) return rejected(Outcome.STALE);
        var downstream = session.getDownstream();
        if (downstream == null) return rejected(Outcome.CHANNEL_INACTIVE);
        var connection = downstream.getSession();
        var channel = connection.getChannel();
        if (channel == null || !channel.isActive()) return rejected(Outcome.CHANNEL_INACTIVE);

        // Geyser can translate directly from the accepted target's runtime ID. This also
        // makes inventory interaction positions relative to that actor in its native translator.
        if (target != null) {
            if (!route.equals(markedTarget.apply(session, source))) return rejected(Outcome.STALE);
            translateWithTarget(id, target.geyserId(), value -> setId.accept(input, value), () -> original.translate(session, input));
            count(Outcome.ROUTED);
            return true;
        }
        // MCProtocolLib writes on the downstream channel loop. Bracket the original
        // translator's writes on that loop so packet order and Geyser's checks stay intact.
        var loop = channel.eventLoop();
        var listener = new SessionAdapter() {
            private boolean routed;
            @Override public void packetSending(PacketSendingEvent event) {
                if (event.isCancelled()) return;
                var packet = event.getPacket();
                var current = markedTarget.apply(session, source);
                var replacement = retargetPacket(packet, source.entity(), route, current,
                        destination);
                if (replacement != packet) {
                    event.setPacket(replacement);
                    if (!routed) {
                        routed = true;
                        count(Outcome.ROUTED);
                    }
                }
            }
        };
        onLoop(loop, () -> connection.addListener(listener));
        try {
            original.translate(session, input);
        } finally {
            onLoop(loop, () -> connection.removeListener(listener));
        }
        return true;
    }

    static void translateWithTarget(long original, long target, java.util.function.LongConsumer setId, Runnable translate) {
        setId.accept(target);
        try {
            translate.run();
        } finally {
            setId.accept(original);
        }
    }

    static ScopedTarget findTarget(String scope, Source source, String provider, UUID hitboxUuid, Integer hitboxId,
                                   Set<Integer> bones, ModelWire.Target base) {
        if (scope == null || !"modelengine".equals(provider) || hitboxId == null || hitboxId < 0) return null;
        var hitbox = new ModelWire.Target(hitboxId, hitboxUuid);
        if (source.bone() ? !bones.contains(source.entity().javaId()) : !hitbox.equals(source.entity())) return null;
        return new ScopedTarget(scope, hitbox, base);
    }

    static Packet retargetPacket(Packet packet, ModelWire.Target source, ScopedTarget expected, ScopedTarget current,
                                 ModelWire.Target destination) {
        if (expected == null || !expected.equals(current)) return packet;
        if (packet instanceof ServerboundAttackPacket attack && attack.getEntityId() == source.javaId()) {
            return attack.withEntityId(destination.javaId());
        }
        if (packet instanceof ServerboundInteractPacket interact && interact.getEntityId() == source.javaId()) {
            return interact.withEntityId(destination.javaId());
        }
        return packet;
    }

    private static void onLoop(io.netty.channel.EventLoop loop, Runnable action) {
        if (loop.inEventLoop()) action.run();
        else loop.execute(action);
    }

    synchronized void close() {
        closed = true;
        if (interact != null) interact.restore().run();
        if (transaction != null) transaction.restore().run();
    }
}

