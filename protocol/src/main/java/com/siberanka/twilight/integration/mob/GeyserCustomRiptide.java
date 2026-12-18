/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.mob;

import com.siberanka.twilight.geyser.GeyserEvents;
import com.siberanka.twilight.geyser.TranslatorChain;
import org.cloudburstmc.math.vector.Vector3f;
import org.cloudburstmc.nbt.NbtType;
import org.cloudburstmc.protocol.bedrock.data.entity.EntityFlag;
import org.cloudburstmc.protocol.bedrock.packet.SetEntityMotionPacket;
import org.geysermc.geyser.api.GeyserApi;
import org.geysermc.geyser.api.event.EventRegistrar;
import org.geysermc.geyser.api.event.lifecycle.GeyserPostInitializeEvent;
import org.geysermc.geyser.api.event.lifecycle.GeyserPostReloadEvent;
import org.geysermc.geyser.item.Items;
import org.geysermc.geyser.registry.Registries;
import org.geysermc.geyser.session.GeyserSession;
import org.geysermc.geyser.translator.item.ItemTranslator;
import org.geysermc.geyser.translator.protocol.PacketTranslator;
import org.geysermc.mcprotocollib.network.packet.Packet;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundSetEntityDataPacket;

import java.util.logging.Logger;

/** Adds the missing launch for custom Bedrock tridents. */
public final class GeyserCustomRiptide implements AutoCloseable {
    private final Logger logger;
    private final EventRegistrar registrar;
    private final Hook hook = new Hook();
    private volatile boolean disabled;

    private GeyserCustomRiptide(Object owner, Logger logger) {
        this.logger = logger;
        this.registrar = EventRegistrar.of(owner);
    }

    /** Creates and attaches the bridge when packet translators are ready. */
    public static GeyserCustomRiptide create(Object owner, Logger logger) {
        GeyserCustomRiptide bridge = new GeyserCustomRiptide(owner, logger);
        GeyserEvents.subscribe(bridge.registrar, GeyserPostInitializeEvent.class, event -> bridge.attach());
        GeyserEvents.subscribe(bridge.registrar, GeyserPostReloadEvent.class, event -> bridge.attach());
        if (Registries.JAVA_PACKET_TRANSLATORS.get().get(ClientboundSetEntityDataPacket.class) != null) bridge.attach();
        return bridge;
    }

    private synchronized void attach() {
        if (disabled) return;
        try {
            var translators = Registries.JAVA_PACKET_TRANSLATORS.get();
            PacketTranslator<? extends Packet> current = translators.get(ClientboundSetEntityDataPacket.class);
            if (current == null || TranslatorChain.installed(current, hook)) return;
            hook.original = current;
            translators.put(ClientboundSetEntityDataPacket.class, hook);
        } catch (Exception | LinkageError failure) {
            disable();
        }
    }

    private synchronized void disable() {
        if (!disabled) {
            disabled = true;
            try {
                logger.warning("custom trident riptide disabled for this Geyser build");
            } catch (RuntimeException | LinkageError ignored) {
                // Logging must not prevent the original translator from running.
            }
        }
    }

    @Override public synchronized void close() {
        GeyserApi.api().eventBus().unregisterAll(registrar);
        if (hook.original != null) Registries.JAVA_PACKET_TRANSLATORS.get().replace(ClientboundSetEntityDataPacket.class, hook, hook.original);
    }

    private void launch(GeyserSession session) {
        var player = session.getPlayerEntity();
        var inventory = session.getPlayerInventory();
        var stack = inventory.getItemInHand();
        if (stack == null || stack.asItem() != Items.TRIDENT) stack = inventory.getOffhand();
        if (stack == null || stack.asItem() != Items.TRIDENT) return;
        var item = ItemTranslator.translateToBedrock(session, stack);
        if ("minecraft:trident".equals(item.getDefinition().getIdentifier()) || item.getTag() == null) return;
        for (var enchantment : item.getTag().getList("ench", NbtType.COMPOUND)) {
            if (enchantment.getShort("id") != 30) continue;
            var motion = RiptideLaunch.launch(player.getYaw(), player.getPitch(), enchantment.getShort("lvl"));
            if (motion == null) return;
            var packet = new SetEntityMotionPacket();
            packet.setRuntimeEntityId(player.geyserId());
            packet.setMotion(Vector3f.from(motion.x(), motion.y(), motion.z()));
            session.sendUpstreamPacket(packet);
            return;
        }
    }

    private final class Hook extends PacketTranslator<ClientboundSetEntityDataPacket> implements TranslatorChain.Link {
        private volatile PacketTranslator<? extends Packet> original;

        @SuppressWarnings("unchecked")
        @Override public void translate(GeyserSession session, ClientboundSetEntityDataPacket packet) {
            boolean observe = false;
            boolean before = false;
            if (!disabled) {
                try {
                    observe = packet.getEntityId() == session.getPlayerEntity().javaId();
                    if (observe) before = session.getPlayerEntity().getFlag(EntityFlag.DAMAGE_NEARBY_MOBS);
                } catch (Exception | LinkageError failure) {
                    disable();
                }
            }
            ((PacketTranslator<ClientboundSetEntityDataPacket>) original).translate(session, packet);
            if (!disabled && observe && !before) {
                try {
                    if (session.getPlayerEntity().getFlag(EntityFlag.DAMAGE_NEARBY_MOBS)) launch(session);
                } catch (Exception | LinkageError failure) {
                    disable();
                }
            }
        }

        @Override public boolean shouldExecuteInEventLoop() {
            return original.shouldExecuteInEventLoop();
        }

        @Override public Object next() {
            return original;
        }
    }
}
