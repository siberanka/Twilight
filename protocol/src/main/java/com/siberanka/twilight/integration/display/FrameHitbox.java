/* Copyright (c) 2026 siberanka. Twilight License, see LICENSE. */
package com.siberanka.twilight.integration.display;
import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.nbt.NbtType;
import java.util.List;

/** The current Geyser/Bedrock custom hitbox NBT wire shape, independent of shadow-producing bounds. */
final class FrameHitbox {
    private FrameHitbox() {}
    static NbtMap metadata(boolean flat) {
        float height = flat ? 0.0625f : 0.75f;
        NbtMap box = NbtMap.builder().putFloat("MinX", -0.375f).putFloat("MinY", 0)
                .putFloat("MinZ", -0.375f).putFloat("MaxX", 0.375f).putFloat("MaxY", height)
                .putFloat("MaxZ", 0.375f).putFloat("PivotX", 0).putFloat("PivotY", 0).putFloat("PivotZ", 0).build();
        return NbtMap.builder().putList("Hitboxes", NbtType.COMPOUND, List.of(box)).build();
    }
}
