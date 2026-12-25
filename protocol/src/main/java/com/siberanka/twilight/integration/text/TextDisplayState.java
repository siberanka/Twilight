/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.text;

import com.siberanka.twilight.text.TextLayout;
import org.cloudburstmc.math.vector.Vector3f;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.EntityMetadata;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.type.ByteEntityMetadata;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.type.IntEntityMetadata;

import java.util.HashMap;
import java.util.Map;

/** The latest Java text display metadata for one session (Geyser keeps no alignment flags). */
final class TextDisplayState {
    /** Metadata indices of a text display, identical in Geyser 2.11.3 and 2.12.2. */
    static final int TRANSLATION = 11, BILLBOARD = 15, TEXT = 23, LINE_WIDTH = 24, STYLE_FLAGS = 27;
    private static final int ALIGN_LEFT = 0x08, ALIGN_RIGHT = 0x10;

    /**
     * @param facing whether Java turns the display towards the viewer
     * @param depth the translation's third axis: towards the viewer when {@code facing}
     */
    record Settings(int lineWidth, byte flags, boolean facing, float depth) {
        Settings(int lineWidth, byte flags) {
            this(lineWidth, flags, false, 0);
        }

        TextLayout.Align align() {
            if ((flags & ALIGN_LEFT) != 0) return TextLayout.Align.LEFT;
            if ((flags & ALIGN_RIGHT) != 0) return TextLayout.Align.RIGHT;
            return TextLayout.Align.CENTER;
        }
    }

    private final Map<Integer, Settings> displays = new HashMap<>();

    synchronized Settings update(int id, EntityMetadata<?, ?>[] metadata) {
        Settings previous = displays.get(id);
        if (previous == null) {
            if (displays.size() >= 4096) displays.clear();
            previous = new Settings(200, (byte) 0);
        }
        int width = previous.lineWidth();
        byte flags = previous.flags();
        boolean facing = previous.facing();
        float depth = previous.depth();
        for (EntityMetadata<?, ?> entry : metadata) {
            if (entry.getId() == LINE_WIDTH && entry instanceof IntEntityMetadata value) {
                width = value.getPrimitiveValue();
            } else if (entry.getId() == STYLE_FLAGS && entry instanceof ByteEntityMetadata value) {
                flags = value.getPrimitiveValue();
            } else if (entry.getId() == BILLBOARD && entry instanceof ByteEntityMetadata value) {
                facing = value.getPrimitiveValue() != 0;
            } else if (entry.getId() == TRANSLATION && entry.getValue() instanceof Vector3f moved) {
                depth = moved.getZ();
            }
        }
        Settings current = new Settings(width, flags, facing, depth);
        displays.put(id, current);
        return current;
    }
}
