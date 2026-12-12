package com.siberanka.twilight.integration.display;
import org.cloudburstmc.nbt.NbtType;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class FrameHitboxTest {
    @Test void retainsIndependentFrameHitbox() {
        var flat = FrameHitbox.metadata(true).getList("Hitboxes",NbtType.COMPOUND).getFirst();
        var wall = FrameHitbox.metadata(false).getList("Hitboxes",NbtType.COMPOUND).getFirst();
        assertEquals(.0625f,flat.getFloat("MaxY"));
        assertEquals(.75f,wall.getFloat("MaxY"));
        assertEquals(-.375f,wall.getFloat("MinX"));
    }
}
