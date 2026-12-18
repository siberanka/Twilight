/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.text;

import com.siberanka.twilight.geyser.GeyserEvents;
import com.siberanka.twilight.geyser.TranslatorChain;
import com.siberanka.twilight.text.TextLayoutTable;
import org.cloudburstmc.nbt.NbtList;
import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.nbt.NbtType;
import org.geysermc.geyser.api.event.EventRegistrar;
import org.geysermc.geyser.api.event.lifecycle.GeyserPostInitializeEvent;
import org.geysermc.geyser.api.event.lifecycle.GeyserPostReloadEvent;
import org.geysermc.geyser.registry.Registries;
import org.geysermc.geyser.session.GeyserSession;
import org.geysermc.geyser.translator.item.ItemTranslator;
import org.geysermc.geyser.translator.protocol.PacketTranslator;
import org.geysermc.mcprotocollib.network.packet.Packet;
import org.geysermc.mcprotocollib.protocol.data.game.item.ItemStack;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.inventory.ClientboundContainerSetContentPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.inventory.ClientboundContainerSetSlotPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.inventory.ClientboundSetCursorItemPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.inventory.ClientboundSetPlayerInventoryPacket;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Records item text before Geyser translates Java inventory packets. */
public final class ItemTextBridge implements AutoCloseable {
    private final GeyserTextLayoutBridge.LayoutSource source;
    private final Logger logger;
    private final EventRegistrar registrar;
    private final Map<Class<? extends Packet>, Surface<?>> surfaces = new LinkedHashMap<>();
    private final Map<GeyserSession, SessionState> sessions = Collections.synchronizedMap(new WeakHashMap<>());

    private ItemTextBridge(Object owner, GeyserTextLayoutBridge.LayoutSource source, Logger logger) {
        this.source = source;
        this.logger = logger;
        this.registrar = EventRegistrar.of(owner);
        try { surface(ClientboundContainerSetContentPacket.class, (s, p, t, state) -> {
            for (ItemStack stack : p.getItems()) recordStack(s, t, state, stack);
            recordStack(s, t, state, p.getCarriedItem());
        }); } catch (LinkageError missing) { logger.info("Container content packet unavailable for item text."); }
        try { surface(ClientboundContainerSetSlotPacket.class, (s, p, t, state) -> recordStack(s, t, state, p.getItem())); }
        catch (LinkageError missing) { logger.info("Container slot packet unavailable for item text."); }
        try { surface(ClientboundSetCursorItemPacket.class, (s, p, t, state) -> recordStack(s, t, state, p.getContents())); }
        catch (LinkageError missing) { logger.info("Cursor item packet unavailable for item text."); }
        try { surface(ClientboundSetPlayerInventoryPacket.class, (s, p, t, state) -> recordStack(s, t, state, p.getContents())); }
        catch (LinkageError missing) { logger.info("Player inventory packet unavailable for item text."); }
    }

    /** Creates a bridge and follows Geyser initialization and reloads. */
    public static ItemTextBridge create(Object owner, GeyserTextLayoutBridge.LayoutSource source, Logger logger) {
        ItemTextBridge bridge = new ItemTextBridge(owner, source, logger);
        GeyserEvents.subscribe(bridge.registrar, GeyserPostInitializeEvent.class, event -> bridge.attach());
        GeyserEvents.subscribe(bridge.registrar, GeyserPostReloadEvent.class, event -> bridge.attach());
        if (!Registries.JAVA_PACKET_TRANSLATORS.get().isEmpty()) bridge.attach();
        return bridge;
    }

    private <P extends Packet> void surface(Class<P> type, Recorder<P> recorder) {
        surfaces.put(type, new Surface<>(type, recorder));
    }

    private synchronized void attach() {
        var translators = Registries.JAVA_PACKET_TRANSLATORS.get();
        for (Surface<?> surface : surfaces.values()) {
            try {
                PacketTranslator<? extends Packet> current = translators.get(surface.type);
                if (current != null && !TranslatorChain.installed(current, surface)) {
                    surface.original = current;
                    translators.put(surface.type, surface);
                }
            } catch (LinkageError failure) {
                logger.log(Level.WARNING, "Could not register item text for " + surface.type.getSimpleName(), failure);
            }
        }
    }

    private void recordStack(GeyserSession session, TextLayoutTable table, SessionState state, ItemStack stack) {
        ItemStack copy = ItemText.aliased(table, stack);
        record(state.map, stack, copy, item -> ItemTranslator.translateToBedrock(session, item).getTag());
    }

    static boolean record(ItemTextMap map, ItemStack stack, ItemStack copy, Function<ItemStack, NbtMap> translate) {
        if (stack == copy) return false;
        NbtMap plain = translate.apply(stack);
        NbtMap alias = translate.apply(copy);
        if (plain == null || alias == null || !(plain.get("display") instanceof NbtMap left)
                || !(alias.get("display") instanceof NbtMap right)) return false;
        boolean changed = false;
        if (left.get("Name") instanceof String a && right.get("Name") instanceof String b && !a.equals(b)) {
            map.record(a, b);
            changed = true;
        }
        if (left.get("Lore") instanceof NbtList<?> a && right.get("Lore") instanceof NbtList<?> b
                && a.getType() == NbtType.STRING && b.getType() == NbtType.STRING && a.size() == b.size()) {
            for (int i = 0; i < a.size(); i++) {
                String original = (String) a.get(i);
                String replacement = (String) b.get(i);
                if (!original.equals(replacement)) {
                    map.record(original, replacement);
                    changed = true;
                }
            }
        }
        return changed;
    }

    static final class SessionState {
        final ItemTextMap map = new ItemTextMap();
        final Set<Class<?>> failures = new HashSet<>();
        TextLayoutTable table;
        boolean attached;

        void table(TextLayoutTable next) {
            if (table != next) {
                map.clear();
                table = next;
            }
        }
    }

    @Override public synchronized void close() {
        GeyserEvents.unregisterAll(registrar);
        var translators = Registries.JAVA_PACKET_TRANSLATORS.get();
        for (Surface<?> surface : surfaces.values()) {
            if (surface.original != null) translators.replace(surface.type, surface, surface.original);
        }
        synchronized (sessions) {
            sessions.values().forEach(state -> state.map.clear());
            sessions.clear();
        }
    }

    @FunctionalInterface
    private interface Recorder<P> {
        void record(GeyserSession session, P packet, TextLayoutTable table, SessionState state);
    }

    private final class Surface<P extends Packet> extends PacketTranslator<P> implements TranslatorChain.Link {
        final Class<P> type;
        final Recorder<P> recorder;
        volatile PacketTranslator<? extends Packet> original;

        Surface(Class<P> type, Recorder<P> recorder) {
            this.type = type;
            this.recorder = recorder;
        }

        @SuppressWarnings("unchecked")
        @Override public void translate(GeyserSession session, P packet) {
            SessionState state = sessions.computeIfAbsent(session, ignored -> new SessionState());
            try {
                synchronized (state) {
                    var layout = source.layout(session);
                    TextLayoutTable table = layout == null ? null : layout.table();
                    state.table(table);
                    if (table != null) {
                        // Attach on the session's first inventory packet, before anything is recorded, so the
                        // handler is in place before the first renamed item reaches the client.
                        if (!state.attached) {
                            state.attached = ItemTextHandler.attach(session, state.map);
                            if (!state.attached) throw new IllegalStateException("Item text handler could not be attached");
                        }
                        recorder.record(session, packet, table, state);
                    }
                }
            } catch (RuntimeException | LinkageError failure) {
                synchronized (state) {
                    if (state.failures.add(type)) logger.log(Level.WARNING, "Item text recording failed for " + type.getSimpleName(), failure);
                }
            }
            ((PacketTranslator<P>) original).translate(session, packet);
        }

        @Override public boolean shouldExecuteInEventLoop() { return original.shouldExecuteInEventLoop(); }
        @Override public Object next() { return original; }
    }
}
