/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.display;

import org.geysermc.mcprotocollib.protocol.data.game.item.ItemStack;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponentType;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponentTypes;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponents;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads the {@code item_model} component of a Java item stack. Its value is an Adventure key, and Adventure is
 * relocated or provided differently on each platform, so the key is read without linking its class.
 */
final class DisplayItems {
    private static final DataComponentType<?> ITEM_MODEL = itemModelType();
    /** The key class is the same for every stack; its method is looked up once per class. */
    private static final ClassValue<Method> AS_STRING = new ClassValue<>() {
        @Override protected Method computeValue(Class<?> type) {
            try {
                return type.getMethod("asString");
            } catch (NoSuchMethodException | RuntimeException absent) {
                return null;
            }
        }
    };

    private DisplayItems() {}

    /** Whether an item model belongs to ModelEngine or BetterModel (their bones are items with such a model). */
    static boolean modelBone(String itemModel) {
        return itemModel != null && (itemModel.startsWith("modelengine:") || itemModel.startsWith("bettermodel:"));
    }

    /** The stack's own {@code item_model} ("namespace:path"), or null when it has none. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static String itemModel(ItemStack stack) {
        if (ITEM_MODEL == null || stack == null) return null;
        DataComponents components = stack.getDataComponentsPatch();
        if (components == null) return null;
        Object key = components.get((DataComponentType) ITEM_MODEL);
        if (key == null) return null;
        Method method = AS_STRING.get(key.getClass());
        if (method != null) {
            try {
                return String.valueOf(method.invoke(key));
            } catch (ReflectiveOperationException | RuntimeException inaccessible) {
                // Adventure's keys print the same text.
            }
        }
        return key.toString();
    }

    /**
     * The model-section keys of a model bone told apart by its custom model data ({@code <item model>|cmd=<n>}, then
     * {@code |str=}), in the order they are tried; empty for a stack without an item model or custom model data.
     */
    static List<String> boneKeys(ItemStack stack) {
        List<String> keys = new ArrayList<>(2);
        String model = itemModel(stack);
        if (model == null) return keys;
        DataComponents components = stack.getDataComponentsPatch();
        var data = components == null ? null : components.get(DataComponentTypes.CUSTOM_MODEL_DATA);
        if (data != null) {
            if (!data.floats().isEmpty()) keys.add(DisplayKeys.modelCustomModelData(model, data.floats().getFirst()));
            if (!data.strings().isEmpty()) keys.add(DisplayKeys.modelCustomModelString(model, data.strings().getFirst()));
        }
        keys.removeIf(key -> !DisplayKeys.validModelVariant(key));
        return keys;
    }

    /** The {@link DisplayKeys} of a stack: its item model and its custom model data on the base item. */
    static List<String> keys(ItemStack stack) {
        List<String> keys = new ArrayList<>(3);
        if (stack == null || stack.getAmount() <= 0) return keys;
        String model = itemModel(stack);
        if (model != null) keys.add(DisplayKeys.model(model));
        DataComponents components = stack.getDataComponentsPatch();
        if (components != null) {
            var data = components.get(DataComponentTypes.CUSTOM_MODEL_DATA);
            String base = baseItem(stack.getId());
            if (data != null && base != null) {
                if (!data.floats().isEmpty()) keys.add(DisplayKeys.customModelData(base, data.floats().getFirst()));
                if (!data.strings().isEmpty()) keys.add(DisplayKeys.customModelString(base, data.strings().getFirst()));
            }
        }
        keys.removeIf(key -> !DisplayKeys.valid(key));
        return keys;
    }

    /** The dyed colour component (0xRRGGBB), or -1 when absent. */
    static int dyedColor(ItemStack stack) {
        if (stack == null) return -1;
        DataComponents components = stack.getDataComponentsPatch();
        if (components == null) return -1;
        try {
            Integer dyed = components.get(DataComponentTypes.DYED_COLOR);
            return dyed == null ? -1 : dyed & 0xFFFFFF;
        } catch (RuntimeException | LinkageError unreadable) {
            return -1;
        }
    }

    /**
     * The dye colour Java multiplies the item with (0xRRGGBB): the {@code dyed_color} component (leather armour,
     * BetterModel and ModelEngine bone tints and damage flashes), else the first colour of the custom model data;
     * -1 for an undyed stack. Displays without an exact dyed variant draw it as an overlay.
     */
    static int tint(ItemStack stack) {
        if (stack == null) return -1;
        DataComponents components = stack.getDataComponentsPatch();
        if (components == null) return -1;
        try {
            Integer dyed = components.get(DataComponentTypes.DYED_COLOR);
            if (dyed != null) return dyed & 0xFFFFFF;
            var data = components.get(DataComponentTypes.CUSTOM_MODEL_DATA);
            if (data != null && !data.colors().isEmpty()) return data.colors().getFirst() & 0xFFFFFF;
        } catch (RuntimeException | LinkageError unreadable) {
            // A stack the build cannot read shows untinted.
        }
        return -1;
    }

    /**
     * The skin hash of a player head stack (its profile's textures, as Geyser resolves them), or null for other items
     * and heads whose profile is not resolved yet.
     */
    static String skin(ItemStack stack) {
        if (stack == null || !"minecraft:player_head".equals(baseItem(stack.getId()))) return null;
        DataComponents components = stack.getDataComponentsPatch();
        if (components == null) return null;
        try {
            var profile = components.get(DataComponentTypes.PROFILE);
            if (profile == null) return null;
            var resolved = org.geysermc.geyser.skin.SkinManager.resolveProfile(profile).getNow(null);
            if (resolved == null) return null;
            var texture = org.geysermc.geyser.skin.SkinManager.getTextureDataFromProfile(resolved,
                    org.geysermc.mcprotocollib.auth.texture.TextureType.SKIN);
            String hash = texture == null ? null : texture.getHash();
            return com.siberanka.twilight.geyser.HeadTextures.valid(hash) ? hash : null;
        } catch (RuntimeException | LinkageError unresolved) {
            return null;
        }
    }

    static String baseItem(int javaId) {
        return GeyserRegistries.itemIdentifier(javaId);
    }

    private static DataComponentType<?> itemModelType() {
        try {
            return (DataComponentType<?>) DataComponentTypes.class.getField("ITEM_MODEL").get(null);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError absent) {
            return null;
        }
    }
}
