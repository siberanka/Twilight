package com.siberanka.twilight.source;

import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalDouble;
import java.util.Set;

/**
 * @param equipment where the item is worn and the equipment asset Java draws on the body there ({@code equippable}
 *                  component, 1.21.2+), when the item has one
 */
public record CustomItemDescriptor(
        String provider,
        String baseItem,
        Optional<String> itemModel,
        OptionalInt customModelData,
        String displayName,
        Optional<Equipment> equipment,
        Optional<Use> use
) {
    public CustomItemDescriptor {
        equipment = equipment == null ? Optional.empty() : equipment;
        use = use == null ? Optional.empty() : use;
    }

    public CustomItemDescriptor(String provider, String baseItem, Optional<String> itemModel,
                                OptionalInt customModelData, String displayName, Optional<Equipment> equipment) {
        this(provider, baseItem, itemModel, customModelData, displayName, equipment, Optional.empty());
    }

    public CustomItemDescriptor(String provider, String baseItem, Optional<String> itemModel,
                                OptionalInt customModelData, String displayName) {
        this(provider, baseItem, itemModel, customModelData, displayName, Optional.empty());
    }

    /** Validated use components reported by the server. */
    public record Use(OptionalDouble consumeSeconds, Optional<String> animation, OptionalInt nutrition,
                      OptionalDouble saturation, boolean canAlwaysEat, boolean consumable, boolean food) {
        /** The animations Geyser's item mappings accept; others (horn, bundle, trident) keep Geyser's default. */
        static final Set<String> GEYSER_ANIMATIONS = Set.of("none", "eat", "drink", "block", "bow", "spear", "crossbow",
                "spyglass", "brush");

        public Use {
            if (consumeSeconds == null || consumeSeconds.isPresent() && (!Double.isFinite(consumeSeconds.getAsDouble())
                    || consumeSeconds.getAsDouble() <= 0 || consumeSeconds.getAsDouble() > 1e7)) consumeSeconds = OptionalDouble.empty();
            if (animation == null || animation.isPresent() && !GEYSER_ANIMATIONS.contains(animation.get())) animation = Optional.empty();
            if (nutrition == null || nutrition.isPresent() && (nutrition.getAsInt() < 0 || nutrition.getAsInt() > 10000)) nutrition = OptionalInt.empty();
            if (saturation == null || saturation.isPresent() && (!Double.isFinite(saturation.getAsDouble())
                    || saturation.getAsDouble() < 0)) saturation = OptionalDouble.empty();
        }
    }

    /**
     * @param slot    head, chest, legs, feet or body
     * @param assetId the equipment asset ({@code assets/<ns>/equipment/<path>.json}); empty draws nothing on the
     *                body (Java then shows the item's own model on the head for the head slot)
     * @param dye     the item's dye colour (RGB), which tints dyeable layers (leather)
     */
    public record Equipment(String slot, Optional<String> assetId, OptionalInt dye) {
        public static final Set<String> SLOTS = Set.of("head", "chest", "legs", "feet", "body");

        public Equipment {
            if (slot == null || !SLOTS.contains(slot)) throw new IllegalArgumentException("unknown equipment slot " + slot);
            assetId = assetId == null ? Optional.empty() : assetId;
            dye = dye == null ? OptionalInt.empty() : dye;
        }

        public Equipment(String slot, Optional<String> assetId) {
            this(slot, assetId, OptionalInt.empty());
        }
    }
}
