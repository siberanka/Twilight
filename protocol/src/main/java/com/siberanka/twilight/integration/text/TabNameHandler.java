/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.text;

import com.siberanka.twilight.network.BedrockNetwork;
import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import org.cloudburstmc.protocol.bedrock.netty.BedrockPacketWrapper;
import org.cloudburstmc.protocol.bedrock.netty.codec.packet.BedrockPacketCodec;
import org.cloudburstmc.protocol.bedrock.packet.PlayerListPacket;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Substitutes recorded player-list names on a Bedrock connection. */
public final class TabNameHandler extends ChannelDuplexHandler {
    public static final String NAME = "twilight-tab-names";
    private static final Logger LOGGER = Logger.getLogger(TabNameHandler.class.getName());
    private final TabNames names;
    private boolean failed;

    /** Creates a handler using the session's recorded names. */
    public TabNameHandler(TabNames names) {
        this.names = names;
    }

    /** Schedules installation after the packet codec when the channel is available. */
    public static boolean attach(Object geyserSession, TabNames names) {
        Channel channel = BedrockNetwork.channel(geyserSession);
        if (channel == null) return false;
        try {
            Runnable install = () -> {
                try {
                    if (channel.isActive() && channel.pipeline().get(NAME) == null
                            && channel.pipeline().get(BedrockPacketCodec.NAME) != null) {
                        channel.pipeline().addAfter(BedrockPacketCodec.NAME, NAME, new TabNameHandler(names));
                    }
                } catch (Throwable failure) {
                    LOGGER.log(Level.WARNING, "Could not add the player-list name handler", failure);
                }
            };
            // Inline on the event loop so the next write passes the handler.
            if (channel.eventLoop().inEventLoop()) install.run();
            else channel.eventLoop().execute(install);
            return true;
        } catch (Throwable failure) {
            return false;
        }
    }

    @Override
    public void write(ChannelHandlerContext ctx, Object message, ChannelPromise promise) {
        try {
            if (!failed && message instanceof BedrockPacketWrapper wrapper
                    && wrapper.getPacket() instanceof PlayerListPacket packet
                    && packet.getAction() == PlayerListPacket.Action.ADD) {
                List<PlayerListPacket.Entry> entries = new ArrayList<>(packet.getEntries().size());
                boolean changed = false;
                for (PlayerListPacket.Entry entry : packet.getEntries()) {
                    String name = names.get(entry.getUuid());
                    entries.add(name == null ? entry : copy(entry, name));
                    changed |= name != null;
                }
                if (changed) {
                    PlayerListPacket replacement = new PlayerListPacket();
                    replacement.setAction(packet.getAction());
                    replacement.getEntries().addAll(entries);
                    wrapper.setPacket(replacement);
                }
            }
        } catch (Throwable failure) {
            fail(failure);
        }
        try {
            super.write(ctx, message, promise);
        } catch (Throwable failure) {
            fail(failure);
            try {
                promise.tryFailure(failure);
            } catch (Throwable ignored) {
                // A broken promise must not propagate through the handler.
            }
        }
    }

    private static PlayerListPacket.Entry copy(PlayerListPacket.Entry entry, String name) {
        PlayerListPacket.Entry result = new PlayerListPacket.Entry(entry.getUuid());
        result.setAction(entry.getAction());
        result.setEntityId(entry.getEntityId());
        result.setName(name);
        result.setXuid(entry.getXuid());
        result.setPlatformChatId(entry.getPlatformChatId());
        result.setBuildPlatform(entry.getBuildPlatform());
        result.setSkin(entry.getSkin());
        result.setTeacher(entry.isTeacher());
        result.setHost(entry.isHost());
        result.setSubClient(entry.isSubClient());
        result.setTrustedSkin(entry.isTrustedSkin());
        result.setColor(entry.getColor());
        return result;
    }

    private void fail(Throwable failure) {
        if (failed) return;
        failed = true;
        try {
            LOGGER.log(Level.WARNING, "Player-list name substitution stopped for this session; packets pass unchanged", failure);
        } catch (Throwable ignored) {
            // Logging must not interrupt the connection.
        }
    }
}
