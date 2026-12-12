/* Copyright (c) 2026 siberanka. Twilight License, see LICENSE. */
package com.siberanka.twilight.integration.display;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/**
 * Build a detached entity definition. On Geyser 2.12.1-b1318, build(boolean)
 * disappeared and build() unconditionally registers the definition. Never call
 * that registering overload for a replacement: retain the original registry
 * entry until the ownership-checked swap succeeds.
 */
final class DetachedEntityBuilder {
    private static final String[] FIELDS = {
            "factory", "type", "width", "height", "offset", "bedrockDefinition", "translators"
    };

    private DetachedEntityBuilder() {}

    static <T> T build(Object builder, Class<T> definition) {
        try {
            Method legacy;
            try {
                legacy = builder.getClass().getMethod("build", boolean.class);
            } catch (NoSuchMethodException absent) {
                legacy = null;
            }
            if (legacy != null) return definition.cast(legacy.invoke(builder, false));
            // Geyser b1318's public VanillaEntityType constructor takes precisely
            // these builder fields. Resolve the signature from the running jar.
            Class<?>[] types = new Class<?>[FIELDS.length];
            Object[] values = new Object[FIELDS.length];
            for (int i = 0; i < FIELDS.length; i++) {
                Field field = field(builder.getClass(), FIELDS[i]);
                types[i] = field.getType();
                values[i] = field.get(builder);
            }
            if (values[0] == null || values[1] == null || values[5] == null || values[6] == null)
                throw new IllegalStateException("Incomplete detached entity definition");
            return definition.cast(definition.getConstructor(types).newInstance(values));
        } catch (InvocationTargetException failed) {
            throw new IllegalStateException("Geyser detached entity construction failed", failed.getCause());
        } catch (ReflectiveOperationException | RuntimeException failed) {
            throw new IllegalStateException("Unsupported Geyser detached entity builder", failed);
        }
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        for (Class<?> type = owner; type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException absent) {
                // The builder moved several fields into a superclass in newer Geyser.
            }
        }
        throw new NoSuchFieldException(name);
    }
}
