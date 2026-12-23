/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import com.siberanka.twilight.geyser.TranslatorChain;
import org.cloudburstmc.math.vector.Vector3f;
import org.geysermc.geyser.entity.type.Entity;
import org.geysermc.geyser.registry.Registries;
import org.geysermc.geyser.session.GeyserSession;
import org.geysermc.geyser.translator.protocol.PacketTranslator;
import org.geysermc.mcprotocollib.network.packet.Packet;
import org.geysermc.mcprotocollib.protocol.data.game.entity.type.EntityType;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundSetPassengersPacket;

import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Restores the Java seat height for ModelEngine carriers on cloud pivots.
 *
 * <p>Java uses the cloud's full height, while Geyser uses 75%, a difference of 0.125 block
 * for the usual 0.5-block cloud. Other vehicle and passenger pairs keep their own seat rules.
 */
final class ModelSeats implements AutoCloseable {
    private final Predicate<Entity> model;
    private final Logger logger;
    private final AtomicBoolean failureLogged = new AtomicBoolean();
    private final Hook hook = new Hook();
    private volatile boolean closed;

    ModelSeats(Predicate<Entity> model, Logger logger) {
        this.model = model;
        this.logger = logger;
    }

    synchronized void attach() {
        var translators = Registries.JAVA_PACKET_TRANSLATORS.get();
        var current = translators.get(ClientboundSetPassengersPacket.class);
        if (closed || current == null || TranslatorChain.installed(current, hook)) return;
        hook.original = current;
        translators.put(ClientboundSetPassengersPacket.class, hook);
    }

    @Override public synchronized void close() {
        // Another Twilight hook may still wrap this one; it then only hands packets on.
        closed = true;
        if (hook.original != null) Registries.JAVA_PACKET_TRANSLATORS.get()
                .replace(ClientboundSetPassengersPacket.class, hook, hook.original);
    }

    static boolean correct(Entity vehicle, Entity passenger) {
        if (vehicle == null) return false;
        float offset = seat(vehicle.getEntityType(), passenger.getEntityType(), vehicle.getJavaDefinition().height());
        if (Float.isNaN(offset)) return false;
        passenger.setRiderSeatPosition(Vector3f.from(0, offset, 0));
        return true;
    }

    static float seat(EntityType vehicle, EntityType passenger, float vehicleHeight) {
        return vehicle == EntityType.AREA_EFFECT_CLOUD && passenger == EntityType.INTERACTION ? vehicleHeight : Float.NaN;
    }

    private final class Hook extends PacketTranslator<ClientboundSetPassengersPacket> implements TranslatorChain.Link {
        private volatile PacketTranslator<? extends Packet> original;

        @SuppressWarnings("unchecked")
        @Override public void translate(GeyserSession session, ClientboundSetPassengersPacket packet) {
            ((PacketTranslator<ClientboundSetPassengersPacket>) original).translate(session, packet);
            if (closed) return;
            try {
                Entity vehicle = session.getEntityCache().getEntityByJavaId(packet.getEntityId());
                // Only a cloud's passengers need a check against the shown models.
                if (vehicle == null || vehicle.getEntityType() != EntityType.AREA_EFFECT_CLOUD) return;
                for (Entity passenger : new ArrayList<>(vehicle.getPassengers())) {
                    if (passenger != null && model.test(passenger) && correct(vehicle, passenger)) passenger.updateBedrockMetadata();
                }
            } catch (RuntimeException | LinkageError failure) {
                if (failureLogged.compareAndSet(false, true)) {
                    logger.log(Level.WARNING, "Could not correct a model seat; further failures are not logged.", failure);
                }
            }
        }

        @Override public boolean shouldExecuteInEventLoop() { return original.shouldExecuteInEventLoop(); }
        @Override public Object next() { return original; }
    }
}
