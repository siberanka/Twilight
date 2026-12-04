/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import org.geysermc.geyser.api.entity.property.BatchPropertyUpdater;
import org.geysermc.geyser.api.entity.property.GeyserEntityProperty;
import org.geysermc.geyser.api.entity.property.type.GeyserFloatEntityProperty;
import org.geysermc.geyser.api.entity.property.type.GeyserIntEntityProperty;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Resolves the property handles of a model already registered with Geyser. */
final class ModelPropertyHandles {
    private ModelPropertyHandles() {}

    static void update(BatchPropertyUpdater batch, GeyserEntityProperty<?> property, Number value) {
        if (property instanceof GeyserIntEntityProperty integer && value instanceof Integer number) {
            if (number >= integer.min() && number <= integer.max()) batch.update(integer, number);
        } else if (property instanceof GeyserFloatEntityProperty decimal && (value instanceof Float || value instanceof Double)) {
            float number = value.floatValue();
            if (Float.isFinite(number) && number >= decimal.min() && number <= decimal.max()) batch.update(decimal, number);
        }
    }

    static Map<String, GeyserEntityProperty<?>> match(EntityModelCatalog.Model model,
                                                      List<GeyserEntityProperty<?>> registered) {
        if (model.properties().size() != registered.size()) return null;
        Map<String, GeyserEntityProperty<?>> handles = new LinkedHashMap<>();
        for (int index = 0; index < registered.size(); index++) {
            var expected = model.properties().get(index);
            var actual = registered.get(index);
            var id = actual.identifier();
            if (!expected.name().equals(id.namespace() + ":" + id.path()) || !matches(expected, actual)) return null;
            handles.put(expected.name(), actual);
        }
        return handles;
    }

    private static boolean matches(EntityModelCatalog.Prop expected, GeyserEntityProperty<?> actual) {
        if (expected.decimal()) {
            return actual instanceof GeyserFloatEntityProperty f && f.min() == (float) expected.min()
                    && f.max() == (float) expected.max() && f.defaultValue() == (float) expected.def();
        }
        return actual instanceof GeyserIntEntityProperty i && i.min() == (int) expected.min()
                && i.max() == (int) expected.max() && i.defaultValue() == (int) expected.def();
    }
}
