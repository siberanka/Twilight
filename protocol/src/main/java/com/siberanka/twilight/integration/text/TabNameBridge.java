/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.text;

import com.siberanka.twilight.geyser.GeyserEvents;
import com.siberanka.twilight.geyser.TranslatorChain;
import com.siberanka.twilight.text.TextLayout;
import org.cloudburstmc.protocol.bedrock.packet.PlayerListPacket;
import org.geysermc.geyser.api.event.EventRegistrar;
import org.geysermc.geyser.api.event.lifecycle.GeyserPostInitializeEvent;
import org.geysermc.geyser.api.event.lifecycle.GeyserPostReloadEvent;
import org.geysermc.geyser.registry.Registries;
import org.geysermc.geyser.session.GeyserSession;
import org.geysermc.geyser.skin.SkinManager;
import org.geysermc.geyser.text.MinecraftLocale;
import org.geysermc.geyser.translator.protocol.PacketTranslator;
import org.geysermc.mcprotocollib.network.packet.Packet;
import org.geysermc.geyser.translator.text.MessageTranslator;
import org.geysermc.geyser.util.PlayerListUtils;
import org.geysermc.mcprotocollib.protocol.data.game.PlayerListEntryAction;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundPlayerInfoUpdatePacket;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Tracks Java player-list display names for each Bedrock session. */
public final class TabNameBridge implements AutoCloseable {
    private final GeyserTextLayoutBridge.LayoutSource source;
    private final Logger logger;
    private final EventRegistrar registrar;
    private final Map<GeyserSession, State> sessions = Collections.synchronizedMap(new WeakHashMap<>());
    private final Surface surface = new Surface();

    private TabNameBridge(Object owner, GeyserTextLayoutBridge.LayoutSource source, Logger logger) {
        this.source = source;
        this.logger = logger;
        this.registrar = EventRegistrar.of(owner);
    }

    /** Creates the bridge and follows Geyser initialization and reloads. */
    public static TabNameBridge create(Object owner, GeyserTextLayoutBridge.LayoutSource source, Logger logger) {
        TabNameBridge bridge = new TabNameBridge(owner, source, logger);
        GeyserEvents.subscribe(bridge.registrar, GeyserPostInitializeEvent.class, event -> bridge.attach());
        GeyserEvents.subscribe(bridge.registrar, GeyserPostReloadEvent.class, event -> bridge.attach());
        if (!Registries.JAVA_PACKET_TRANSLATORS.get().isEmpty()) bridge.attach();
        return bridge;
    }

    private synchronized void attach() {
        var translators = Registries.JAVA_PACKET_TRANSLATORS.get();
        var current = translators.get(ClientboundPlayerInfoUpdatePacket.class);
        if (current != null && !TranslatorChain.installed(current, surface)) {
            surface.original = current;
            translators.put(ClientboundPlayerInfoUpdatePacket.class, surface);
        }
    }


    /**
     * Records the Bedrock names of the packet's display names before Geyser translates it, so Geyser's own ADD
     * entries already carry them. Returns the player-list uuids whose name changed.
     */
    private List<UUID> record(GeyserSession session, ClientboundPlayerInfoUpdatePacket packet, State state)
            throws ReflectiveOperationException {
        boolean update = packet.getActions().contains(PlayerListEntryAction.UPDATE_DISPLAY_NAME);
        if (!update) return List.of();
        if (!state.attached) {
            state.attached = TabNameHandler.attach(session, state.names);
            if (!state.attached) throw new IllegalStateException("Player-list name handler could not be attached");
        }
        var layout = source.layout(session);
        String locale = session.locale() == null ? "en_us" : session.locale();
        Function<String, String> translations = layout == null || layout.packKeys().isEmpty() ? null
                : key -> layout.packKeys().contains(key) ? MinecraftLocale.getLocaleString(key, locale) : null;
        UUID self = session.getPlayerEntity().uuid();
        List<UUID> changed = new java.util.ArrayList<>();
        for (var entry : packet.getEntries()) {
            if (entry.getProfileId() == null) continue;
            Object component = entry.getClass().getMethod("getDisplayName").invoke(entry);
            String name = null;
            if (component != null) {
                if (layout != null && layout.table() != null) {
                    component = AdventureTextLayout.layout(layout.table(), component, TextLayout.Mode.LEFT, translations);
                }
                name = TabNames.plain(convert(component, locale));
            }
            // Geyser lists the own player under the Bedrock client's uuid (PlayerEntity#getTabListUuid).
            UUID key = entry.getProfileId().equals(self) ? session.getAuthData().uuid() : entry.getProfileId();
            if (state.names.change(key, name)) changed.add(entry.getProfileId());
        }
        return changed;
    }

    /** Re-sends the entries of already listed players whose name changed; a packet that lists them sent them itself. */
    private static void resend(GeyserSession session, ClientboundPlayerInfoUpdatePacket packet, List<UUID> changed) {
        if (changed.isEmpty() || packet.getActions().contains(PlayerListEntryAction.UPDATE_LISTED)
                || PlayerListUtils.shouldLimitPlayerListEntries(session)) return;
        List<PlayerListPacket.Entry> entries = new java.util.ArrayList<>();
        for (UUID id : changed) {
            // Geyser keeps the own player out of this cache; it lists it itself.
            boolean self = id.equals(session.getPlayerEntity().uuid());
            var entity = self ? session.getPlayerEntity() : session.getEntityCache().getPlayerEntity(id);
            if (entity == null || !self && !entity.isListed()) continue;
            PlayerListPacket.Entry entry = SkinManager.buildEntryFromCachedSkin(session, entity);
            // Newer Bedrock versions read the action per entry; without it the session ends.
            entry.setAction(PlayerListPacket.Action.ADD);
            entries.add(entry);
        }
        if (!entries.isEmpty()) PlayerListUtils.batchSendPlayerList(session, entries, PlayerListPacket.Action.ADD);
    }

    private static String convert(Object component, String locale) throws ReflectiveOperationException {
        for (Method method : MessageTranslator.class.getMethods()) {
            Class<?>[] parameters = method.getParameterTypes();
            if (method.getName().equals("convertMessage") && parameters.length == 2
                    && parameters[0].isInstance(component) && parameters[1] == String.class) {
                return (String) method.invoke(null, component, locale);
            }
        }
        throw new NoSuchMethodException("MessageTranslator.convertMessage");
    }

    @Override public synchronized void close() {
        GeyserEvents.unregisterAll(registrar);
        if (surface.original != null) {
            Registries.JAVA_PACKET_TRANSLATORS.get().replace(ClientboundPlayerInfoUpdatePacket.class, surface, surface.original);
        }
        synchronized (sessions) {
            sessions.values().forEach(state -> state.names.clear());
            sessions.clear();
        }
    }

    private static final class State {
        final TabNames names = new TabNames();
        boolean attached;
        boolean failed;
    }

    private final class Surface extends PacketTranslator<ClientboundPlayerInfoUpdatePacket> implements TranslatorChain.Link {
        volatile PacketTranslator<? extends Packet> original;

        @SuppressWarnings("unchecked")
        @Override public void translate(GeyserSession session, ClientboundPlayerInfoUpdatePacket packet) {
            State state = sessions.computeIfAbsent(session, ignored -> new State());
            List<UUID> changed = List.of();
            synchronized (state) {
                try {
                    if (!state.failed) changed = record(session, packet, state);
                } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                    fail(state, failure);
                }
            }
            ((PacketTranslator<ClientboundPlayerInfoUpdatePacket>) original).translate(session, packet);
            try {
                resend(session, packet, changed);
            } catch (RuntimeException | LinkageError failure) {
                synchronized (state) { fail(state, failure); }
            }
        }

        private void fail(State state, Throwable failure) {
            state.names.clear();
            if (!state.failed) {
                state.failed = true;
                logger.log(Level.WARNING, "Player-list name recording failed for this session", failure);
            }
        }

        @Override public boolean shouldExecuteInEventLoop() { return original.shouldExecuteInEventLoop(); }
        @Override public Object next() { return original; }
    }
}
