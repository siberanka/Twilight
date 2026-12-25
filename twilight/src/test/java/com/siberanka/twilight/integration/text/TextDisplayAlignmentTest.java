/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.text;

import com.siberanka.twilight.text.TextLayout;
import com.siberanka.twilight.text.TextLayoutTable;
import net.kyori.adventure.text.Component;
import org.cloudburstmc.math.vector.Vector3f;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.EntityMetadata;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.MetadataTypes;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.type.ByteEntityMetadata;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.type.IntEntityMetadata;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.type.ObjectEntityMetadata;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundSetEntityDataPacket;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class TextDisplayAlignmentTest {
    private static final TextLayoutTable TABLE = new TextLayoutTable(Map.of(), 0xF800, 32);
    private static final TextDisplayState.Settings CENTRED = new TextDisplayState.Settings(200, (byte) 0);
    private static final TextLayoutTable GLYPHS = new TextLayoutTable(Map.of(
            TextLayoutTable.DEFAULT_FONT, Map.of(0xE010, new TextLayoutTable.Entry(0xE010, 0xF010, 0, 8, 9))),
            0xF800, 32);

    @Test
    void leftAlignedTextDisplayIsPaddedAndOthersAreNot() throws Exception {
        Component text = Component.text("\uE010\uE010\n\uE010");
        var packet = new ClientboundSetEntityDataPacket(7, new EntityMetadata<?, ?>[]{
                new ObjectEntityMetadata<>(23, MetadataTypes.COMPONENT, text)});
        var left = new TextDisplayState.Settings(200, (byte) 0x08);
        var centred = TextSurfaces.entityData(packet, GLYPHS, null, id -> CENTRED);
        var aligned = TextSurfaces.entityData(packet, GLYPHS, null, id -> left);
        assertNotEquals(centred.getMetadata()[0].getValue(), aligned.getMetadata()[0].getValue());
        assertEquals(centred.getMetadata()[0].getValue(),
                TextSurfaces.entityData(packet, GLYPHS, null, id -> null).getMetadata()[0].getValue());
    }

    @Test
    void displaysThatFaceTheViewerKeepNoWorldDepth() throws Exception {
        var moved = new ObjectEntityMetadata<>(11, MetadataTypes.VECTOR3, Vector3f.from(0.02, 1.1, 0.02));
        var facing = new ByteEntityMetadata(15, MetadataTypes.BYTE, (byte) 3);
        var state = new TextDisplayState();
        var fixedPacket = new ClientboundSetEntityDataPacket(7, new EntityMetadata<?, ?>[]{moved});
        assertSame(fixedPacket, TextSurfaces.entityData(fixedPacket, TABLE, null, id -> state.update(id, fixedPacket.getMetadata())));
        var packet = new ClientboundSetEntityDataPacket(7, new EntityMetadata<?, ?>[]{moved, facing});
        var sent = TextSurfaces.entityData(packet, TABLE, null, id -> state.update(id, packet.getMetadata()));
        assertEquals(Vector3f.from(0.02, 1.1, 0), sent.getMetadata()[0].getValue());
        assertEquals(Vector3f.from(0.02, 1.1, 0), TextSurfaces.entityData(fixedPacket, TABLE, null,
                id -> state.update(id, fixedPacket.getMetadata())).getMetadata()[0].getValue(), "the billboard is remembered");
    }

    @Test
    void theLaidOutTextOfLayersIsNotLaidOutAgain() throws Exception {
        // Two tiles that touch need two labels; the text between them must keep its spacers.
        Component text = Component.text("\uE010\uE010\uE010");
        var packet = new ClientboundSetEntityDataPacket(7, new EntityMetadata<?, ?>[]{
                new ObjectEntityMetadata<>(23, MetadataTypes.COMPONENT, text)});
        TextLayoutTable tiles = new TextLayoutTable(Map.of(TextLayoutTable.DEFAULT_FONT,
                Map.of(0xE010, new TextLayoutTable.Entry(0xE010, 0xF010, 0, 8, 8))), 0xF800, 32);
        var expected = AdventureTextLayout.displayLayers(tiles, text, null, 200);
        assertEquals(2, expected.size());
        var sent = TextSurfaces.entityData(packet, tiles, null, id -> CENTRED, (id, above) -> true);
        assertEquals(expected.getFirst().component(), sent.getMetadata()[0].getValue());
    }

    @Test
    void stateReadsAlignmentFlags() {
        assertEquals(TextLayout.Align.LEFT, new TextDisplayState.Settings(200, (byte) 0x08).align());
        assertEquals(TextLayout.Align.RIGHT, new TextDisplayState.Settings(200, (byte) 0x10).align());
        assertEquals(TextLayout.Align.CENTER, new TextDisplayState.Settings(200, (byte) 0x07).align());
    }

    @Test
    void stateRetainsWidthAndFlagsAcrossPackets() {
        var state = new TextDisplayState();
        state.update(7, new EntityMetadata<?, ?>[]{new IntEntityMetadata(24, MetadataTypes.INT, 42)});
        var settings = state.update(7, new EntityMetadata<?, ?>[]{new ByteEntityMetadata(27, MetadataTypes.BYTE, (byte) 8)});
        assertEquals(42, settings.lineWidth());
        assertEquals(8, settings.flags());
        assertEquals(200, state.update(8, new EntityMetadata<?, ?>[]{}).lineWidth());
    }

    @Test
    void billboardChangesOnlyForTextDisplays() throws Exception {
        for (byte value = 0; value <= 3; value++) {
            var entry = new ByteEntityMetadata(15, MetadataTypes.BYTE, value);
            var packet = new ClientboundSetEntityDataPacket(7, new EntityMetadata<?, ?>[]{entry});
            var display = TextSurfaces.entityData(packet, TABLE, null, id -> id == 7 ? CENTRED : null);
            byte expected = value == 1 || value == 2 ? (byte) 3 : value;
            assertEquals(expected, ((ByteEntityMetadata) display.getMetadata()[0]).getPrimitiveValue());
            assertEquals(value, entry.getPrimitiveValue());
            assertSame(packet, TextSurfaces.entityData(packet, TABLE, null, id -> null));
        }
    }
}
