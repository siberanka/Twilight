/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.text;

import io.netty.channel.embedded.EmbeddedChannel;
import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.protocol.bedrock.data.definitions.SimpleItemDefinition;
import org.cloudburstmc.protocol.bedrock.data.inventory.ItemData;
import org.cloudburstmc.protocol.bedrock.data.inventory.itemstack.request.ItemStackRequest;
import org.cloudburstmc.protocol.bedrock.data.inventory.itemstack.request.action.ItemStackRequestAction;
import org.cloudburstmc.protocol.bedrock.netty.BedrockPacketWrapper;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;
import org.cloudburstmc.protocol.bedrock.packet.InventoryContentPacket;
import org.cloudburstmc.protocol.bedrock.packet.InventorySlotPacket;
import org.cloudburstmc.protocol.bedrock.packet.ItemStackRequestPacket;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class ItemTextHandlerTest {
    private static ItemTextMap mappings() {
        ItemTextMap map = new ItemTextMap();
        map.record("Sword", "\ue000word");
        return map;
    }

    private static ItemData item(String name) {
        NbtMap tag = name == null ? null : NbtMap.builder().putCompound("display",
                NbtMap.builder().putString("Name", name).build()).build();
        return ItemData.builder().definition(new SimpleItemDefinition("minecraft:stone", 1, false))
                .count(3).damage(2).usingNetId(true).netId(42).tag(tag).build();
    }

    private static BedrockPacketWrapper wrapper(BedrockPacket packet) {
        return BedrockPacketWrapper.create(0, 0, 0, packet, null);
    }

    @Test
    void slotNameAndStorageAreReplaced() {
        EmbeddedChannel channel = new EmbeddedChannel(new ItemTextHandler(mappings()));
        InventorySlotPacket packet = new InventorySlotPacket();
        packet.setItem(item("Sword"));
        packet.setStorageItem(item("Sword"));
        channel.writeOutbound(wrapper(packet));
        BedrockPacketWrapper output = channel.readOutbound();
        InventorySlotPacket result = (InventorySlotPacket) output.getPacket();
        assertEquals("\ue000word", result.getItem().getTag().getCompound("display").getString("Name"));
        assertEquals("\ue000word", result.getStorageItem().getTag().getCompound("display").getString("Name"));
        output.release();
        channel.finishAndReleaseAll();
    }

    @Test
    void contentPreservesFieldsAndUnmatchedInstances() {
        EmbeddedChannel channel = new EmbeddedChannel(new ItemTextHandler(mappings()));
        ItemData matching = item("Sword");
        ItemData unknown = item("Other");
        ItemData noTag = item(null);
        List<ItemData> original = List.of(matching, unknown, noTag);
        InventoryContentPacket packet = new InventoryContentPacket();
        packet.setContents(original);
        channel.writeOutbound(wrapper(packet));
        BedrockPacketWrapper output = channel.readOutbound();
        List<ItemData> result = ((InventoryContentPacket) output.getPacket()).getContents();
        assertNotSame(original, result);
        assertNotSame(matching, result.get(0));
        assertEquals("\ue000word", result.get(0).getTag().getCompound("display").getString("Name"));
        assertEquals(matching.getDefinition(), result.get(0).getDefinition());
        assertEquals(3, result.get(0).getCount());
        assertEquals(2, result.get(0).getDamage());
        assertEquals(42, result.get(0).getNetId());
        assertTrue(result.get(0).isUsingNetId());
        assertSame(unknown, result.get(1));
        assertSame(noTag, result.get(2));
        assertSame(matching, original.get(0));
        output.release();
        channel.finishAndReleaseAll();
    }

    @Test
    void requestFilterIsReversed() {
        EmbeddedChannel channel = new EmbeddedChannel(new ItemTextHandler(mappings()));
        ItemStackRequestAction[] actions = new ItemStackRequestAction[0];
        ItemStackRequest request = new ItemStackRequest(7, actions, new String[]{"\ue000word", "x\ue000"});
        ItemStackRequestPacket packet = new ItemStackRequestPacket();
        packet.getRequests().add(request);
        channel.writeInbound(wrapper(packet));
        BedrockPacketWrapper output = channel.readInbound();
        ItemStackRequest result = ((ItemStackRequestPacket) output.getPacket()).getRequests().get(0);
        assertArrayEquals(new String[]{"Sword", "xS"}, result.getFilterStrings());
        assertEquals(7, result.getRequestId());
        assertSame(actions, result.getActions());
        assertEquals(request.getTextProcessingEventOrigin(), result.getTextProcessingEventOrigin());
        assertEquals("\ue000word", request.getFilterStrings()[0]);
        output.release();
        channel.finishAndReleaseAll();
    }

    @Test
    void failurePassesOriginalAndDisablesLaterRewrites() {
        EmbeddedChannel channel = new EmbeddedChannel(new ItemTextHandler(mappings(), tag -> {
            throw new IllegalStateException("test failure");
        }));
        ItemData first = item("Sword");
        InventorySlotPacket packet = new InventorySlotPacket();
        packet.setItem(first);
        BedrockPacketWrapper original = wrapper(packet);
        channel.writeOutbound(original);
        BedrockPacketWrapper output = channel.readOutbound();
        assertSame(original, output);
        assertSame(first, ((InventorySlotPacket) output.getPacket()).getItem());
        output.release();
        ItemStackRequestPacket incoming = new ItemStackRequestPacket();
        incoming.getRequests().add(new ItemStackRequest(8, new ItemStackRequestAction[0], new String[]{"\ue000word"}));
        channel.writeInbound(wrapper(incoming));
        BedrockPacketWrapper later = channel.readInbound();
        assertSame(incoming, later.getPacket());
        assertEquals("\ue000word", incoming.getRequests().get(0).getFilterStrings()[0]);
        later.release();
        channel.finishAndReleaseAll();
    }
}
