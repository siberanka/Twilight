/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.text;

import com.siberanka.twilight.network.BedrockNetwork;
import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.protocol.bedrock.data.inventory.ItemData;
import org.cloudburstmc.protocol.bedrock.data.inventory.itemstack.request.ItemStackRequest;
import org.cloudburstmc.protocol.bedrock.netty.BedrockPacketWrapper;
import org.cloudburstmc.protocol.bedrock.netty.codec.packet.BedrockPacketCodec;
import org.cloudburstmc.protocol.bedrock.packet.InventoryContentPacket;
import org.cloudburstmc.protocol.bedrock.packet.InventorySlotPacket;
import org.cloudburstmc.protocol.bedrock.packet.ItemStackRequestPacket;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.UnaryOperator;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Substitutes recorded item text on a Bedrock connection. */
public final class ItemTextHandler extends ChannelDuplexHandler {
    public static final String NAME = "twilight-item-text";
    private static final Logger LOGGER = Logger.getLogger(ItemTextHandler.class.getName());
    private final ItemTextMap map;
    private final UnaryOperator<NbtMap> rewriter;
    private boolean failed;

    /** Creates a handler using the session's mappings. */
    public ItemTextHandler(ItemTextMap map) {
        this(map, tag -> ItemText.rewriteTag(tag, map));
    }

    ItemTextHandler(ItemTextMap map, UnaryOperator<NbtMap> rewriter) {
        this.map = map;
        this.rewriter = rewriter;
    }

    /** Schedules installation after the packet codec when the channel is available. */
    public static boolean attach(Object geyserSession, ItemTextMap map) {
        Channel channel = BedrockNetwork.channel(geyserSession);
        if (channel == null) return false;
        try {
            Runnable install = () -> {
                try {
                    if (channel.isActive() && channel.pipeline().get(NAME) == null
                            && channel.pipeline().get(BedrockPacketCodec.NAME) != null) {
                        channel.pipeline().addAfter(BedrockPacketCodec.NAME, NAME, new ItemTextHandler(map));
                    }
                } catch (Throwable failure) {
                    LOGGER.log(Level.WARNING, "Could not add the item text handler", failure);
                }
            };
            // Inline when already on the channel's loop, so the next write passes the handler.
            if (channel.eventLoop().inEventLoop()) install.run();
            else channel.eventLoop().execute(install);
            return true;
        } catch (Throwable failure) {
            return false;
        }
    }

    @Override
    public void write(ChannelHandlerContext ctx, Object message, ChannelPromise promise) throws Exception {
        try {
            if (!failed && message instanceof BedrockPacketWrapper wrapper && wrapper.getPacket() != null) {
                if (wrapper.getPacket() instanceof InventoryContentPacket packet) {
                    List<ItemData> original = packet.getContents();
                    List<ItemData> replacement = new ArrayList<>(original.size());
                    boolean changed = false;
                    for (ItemData item : original) {
                        ItemData next = rewrite(item);
                        replacement.add(next);
                        changed |= next != item;
                    }
                    if (changed) packet.setContents(replacement);
                } else if (wrapper.getPacket() instanceof InventorySlotPacket packet) {
                    ItemData item = packet.getItem();
                    ItemData storage = packet.getStorageItem();
                    ItemData next = rewrite(item);
                    ItemData nextStorage = rewrite(storage);
                    if (next != item) packet.setItem(next);
                    if (nextStorage != storage) packet.setStorageItem(nextStorage);
                }
            }
        } catch (Throwable failure) {
            fail(failure);
        }
        ctx.write(message, promise);
    }

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object message) throws Exception {
        try {
            if (!failed && message instanceof BedrockPacketWrapper wrapper
                    && wrapper.getPacket() instanceof ItemStackRequestPacket packet) {
                List<ItemStackRequest> requests = new ArrayList<>(packet.getRequests().size());
                boolean changed = false;
                for (ItemStackRequest request : packet.getRequests()) {
                    String[] original = request.getFilterStrings();
                    String[] replacement = original.clone();
                    boolean requestChanged = false;
                    for (int i = 0; i < original.length; i++) {
                        replacement[i] = map.plain(original[i]);
                        requestChanged |= !Objects.equals(original[i], replacement[i]);
                    }
                    requests.add(requestChanged ? new ItemStackRequest(request.getRequestId(), request.getActions(),
                            replacement, request.getTextProcessingEventOrigin()) : request);
                    changed |= requestChanged;
                }
                if (changed) {
                    ItemStackRequestPacket replacement = new ItemStackRequestPacket();
                    replacement.getRequests().addAll(requests);
                    wrapper.setPacket(replacement);
                }
            }
        } catch (Throwable failure) {
            fail(failure);
        }
        ctx.fireChannelRead(message);
    }

    private ItemData rewrite(ItemData item) {
        if (item == null || item.getTag() == null) return item;
        NbtMap tag = item.getTag();
        NbtMap next = rewriter.apply(tag);
        return next == tag ? item : item.toBuilder().tag(next).build();
    }

    private void fail(Throwable failure) {
        failed = true;
        try {
            LOGGER.log(Level.WARNING, "Item text substitution stopped for this session; packets pass unchanged", failure);
        } catch (Throwable ignored) {
            // Logging must not interrupt the connection.
        }
    }
}
