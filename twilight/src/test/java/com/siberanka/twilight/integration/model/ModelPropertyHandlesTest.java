/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import org.geysermc.geyser.api.entity.property.type.GeyserFloatEntityProperty;
import org.geysermc.geyser.api.entity.property.type.GeyserIntEntityProperty;
import org.geysermc.geyser.api.util.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ModelPropertyHandlesTest {
    private record PropertyId(String namespace, String path) implements Identifier {}

    private record FloatProperty(Identifier identifier, float min, float max, Float defaultValue)
            implements GeyserFloatEntityProperty {}

    private record IntProperty(Identifier identifier, int min, int max, Integer defaultValue)
            implements GeyserIntEntityProperty {}

    @Test void reusesTheExactRegisteredHandlesAndRejectsOldLayouts() {
        var model = new EntityModelCatalog.Model("twilight:bear", "bettermodel/bear.bbmodel", "bear", "bear",
                List.of(new EntityModelCatalog.Prop("twilight:rx", true, -180, 180, 0),
                        new EntityModelCatalog.Prop("twilight:a0", false, 0, 255, 0)), List.of(), List.of());
        var pose = new FloatProperty(new PropertyId("twilight", "rx"), -180, 180, 0f);
        var animation = new IntProperty(new PropertyId("twilight", "a0"), 0, 255, 0);
        var handles = ModelPropertyHandles.match(model, List.of(pose, animation));
        assertNotNull(handles);
        assertSame(pose, handles.get("twilight:rx"));
        assertSame(animation, handles.get("twilight:a0"));
        assertNull(ModelPropertyHandles.match(model, List.of(animation, pose)));
        assertNull(ModelPropertyHandles.match(model, List.of(
                new FloatProperty(pose.identifier(), -90, 90, 0f), animation)));
        assertNull(ModelPropertyHandles.match(model, List.of(
                new IntProperty(pose.identifier(), -180, 180, 0), animation)));
    }
}
