package com.siberanka.twilight.source;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalDouble;
import java.util.Locale;
import java.util.Set;

public final class BukkitItemCollector {
    private static final int MAX_REPORTED_PROVIDER_ISSUES = 64;
    private static final List<ProviderProbe> PROVIDERS = List.of(
            new ProviderProbe("ItemsAdder", "dev.lone.itemsadder.api.CustomStack",
                    List.of("getNamespacedIdsInRegistry"), List.of("getInstance")),
            new ProviderProbe("CraftEngine", "net.momirealms.craftengine.bukkit.api.CraftEngineItems",
                    List.of("loadedItems"), List.of("byId")),
            new ProviderProbe("Oraxen", "io.th0rgal.oraxen.api.OraxenItems",
                    List.of("getItemNames"), List.of("getItemById")),
            new ProviderProbe("Nexo", "com.nexomc.nexo.api.NexoItems",
                    List.of("itemNames", "getItemNames"), List.of("itemFromId", "getItemById"))
    );

    private BukkitItemCollector() {}

    public static CollectionResult collect() {
        return collect(List.of());
    }

    /** Collects runtime items together with previously learned stacks. */
    public static CollectionResult collect(java.util.Collection<ItemStack> learned) {
        Map<String, CustomItemDescriptor> descriptors = new LinkedHashMap<>();
        Set<String> issues = new LinkedHashSet<>();
        Set<String> notices = new LinkedHashSet<>();
        collectRecipes(descriptors, notices);
        Bukkit.getOnlinePlayers().forEach(player -> {
            for (ItemStack stack : player.getInventory().getContents()) add("inventory", stack, descriptors);
        });
        for (ItemStack stack : learned) add("learned", stack, descriptors);
        for (ProviderProbe probe : PROVIDERS) probe.collect(descriptors, issues, notices);
        collectBetterModel(descriptors, issues);
        collectModelEngine(descriptors, issues);
        return new CollectionResult(List.copyOf(descriptors.values()), List.copyOf(issues), List.copyOf(notices),
                baseEquipment());
    }

    /**
     * What every armour item is worn as before any pack changes it (item id to slot and equipment asset). An item that
     * only a resource pack's model override describes has no live item to read this from, yet Java draws its base
     * item's armour on it. Empty where the server exposes no equippable data (Spigot, servers before 1.21.2).
     */
    static Map<String, CustomItemDescriptor.Equipment> baseEquipment() {
        Map<String, CustomItemDescriptor.Equipment> result = new java.util.TreeMap<>();
        for (org.bukkit.Material material : org.bukkit.Material.values()) {
            try {
                if (material.isLegacy() || !material.isItem() || material.isAir()) continue;
                ItemStack stack = new ItemStack(material);
                Optional<CustomItemDescriptor.Equipment> worn = equipment(stack, stack.getItemMeta());
                if (worn.isEmpty() || worn.get().assetId().isEmpty()) continue;
                if (!ARMOUR_SLOTS.contains(worn.get().slot())) continue;
                result.put(material.getKey().toString(), worn.get());
            } catch (RuntimeException | LinkageError skipped) {
                // One material the server cannot build a stack of must not hide the others.
            }
        }
        return java.util.Collections.unmodifiableMap(result);
    }

    private static final Set<String> ARMOUR_SLOTS = Set.of("head", "chest", "legs", "feet");

    /** A notice with this prefix is expected content, not a problem: it is logged at info level without the prefix. */
    public static final String INFO = "info: ";

    /**
     * Recipe results. The server converts each recipe while iterating, and a plugin's or data pack's broken recipe
     * (one with an empty result, for example when an ingredient tag it overrides holds no item) makes that throw;
     * such a recipe has no item Twilight could show, so it is skipped (and named once) instead of stopping the build.
     */
    static void collectRecipes(Map<String, CustomItemDescriptor> descriptors, Set<String> notices) {
        collectRecipes(Bukkit::recipeIterator, descriptors, notices);
    }

    static void collectRecipes(java.util.function.Supplier<java.util.Iterator<org.bukkit.inventory.Recipe>> source,
                               Map<String, CustomItemDescriptor> descriptors, Set<String> notices) {
        int skipped = 0;
        Set<String> causes = new java.util.LinkedHashSet<>(), names = new java.util.LinkedHashSet<>();
        java.util.Iterator<org.bukkit.inventory.Recipe> recipes;
        try {
            recipes = source.get();
        } catch (RuntimeException | LinkageError unavailable) {
            notices.add("recipes could not be read: " + describe(unavailable));
            return;
        }
        // Bounded: an iterator that keeps failing without advancing cannot hold the build forever.
        for (int read = 0; read < 1_000_000; read++) {
            try {
                if (!recipes.hasNext()) break;
                add("recipe", recipes.next().getResult(), descriptors);
            } catch (RuntimeException | LinkageError broken) {
                skipped++;
                if (causes.size() < 3) causes.add(describe(broken));
                String name = failingRecipe(recipes);
                if (name != null && names.size() < 5) names.add(name);
                if (skipped > 10_000) break;
            }
        }
        if (skipped > 0) {
            notices.add(INFO + skipped + " recipe(s) skipped: " + (names.isEmpty() ? "" : String.join(", ", names) + " ")
                    + "cannot be converted (" + String.join("; ", causes) + "), so it has no result item to show."
                    + " Not a Twilight problem; check the plugin or data pack that registers it.");
        }
    }

    /** The recipe the server's iterator was converting when it failed (its holder is kept in a field), or null. */
    private static String failingRecipe(java.util.Iterator<?> iterator) {
        try {
            java.lang.reflect.Field field = iterator.getClass().getDeclaredField("currentRecipe");
            field.setAccessible(true);
            Object holder = field.get(iterator);
            if (holder == null) return null;
            Object id = holder.getClass().getMethod("id").invoke(holder);
            String text = String.valueOf(id);
            int slash = text.lastIndexOf(" / ");
            if (slash >= 0) text = text.substring(slash + 3, text.endsWith("]") ? text.length() - 1 : text.length());
            return text.isBlank() ? null : text;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return null;
        }
    }

    private static void collectModelEngine(Map<String, CustomItemDescriptor> output, Set<String> issues) {
        Plugin provider = Bukkit.getPluginManager().getPlugin("ModelEngine");
        if (provider == null || !provider.isEnabled()) return;
        int before = output.size();
        String registryFailure = null;
        try {
            collectModelEngineRegistry(provider, output);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            registryFailure = describe(failure);
        }
        if (output.size() > before) return;
        // The registry gave nothing (another API version, models still loading): the bone items are read from the
        // resource pack ModelEngine generated, so its models still reach Bedrock.
        try {
            for (CustomItemDescriptor bone : ModelEngineFiles.descriptors(provider.getDataFolder().toPath())) {
                String key = bone.baseItem() + '|' + bone.itemModel().orElse("") + '|';
                output.putIfAbsent(key, bone);
            }
        } catch (java.io.IOException | RuntimeException failure) {
            issue(issues, "ModelEngine's generated item definitions could not be read: " + describe(failure));
            return;
        }
        if (registryFailure != null && output.size() == before) {
            issue(issues, "ModelEngine model registry could not be read: " + registryFailure);
        }
    }

    private static void collectModelEngineRegistry(Plugin provider, Map<String, CustomItemDescriptor> output)
            throws ReflectiveOperationException {
        Class<?> api = Class.forName("com.ticxo.modelengine.api.ModelEngineAPI", false, provider.getClass().getClassLoader());
        Object instance = api.getMethod("getAPI").invoke(null);
        Object registry = api.getMethod("getModelRegistry").invoke(instance);
        Object values = registry.getClass().getMethod("getValues").invoke(registry);
        if (!(values instanceof Iterable<?> models)) throw new IllegalStateException("Unsupported model registry");
        for (Object model : models) {
            Object flatMap = model.getClass().getMethod("getFlatMap").invoke(model);
            if (!(flatMap instanceof Map<?, ?> bones)) throw new IllegalStateException("Unsupported bone registry");
            for (Object bone : bones.values()) {
                if (!Boolean.TRUE.equals(bone.getClass().getMethod("isRenderer").invoke(bone))) continue;
                Object modelData = bone.getClass().getMethod("getModelData").invoke(bone);
                if (modelData == null) continue;
                Object stacks = modelData.getClass().getMethod("createItemStack").invoke(modelData);
                if (!(stacks instanceof Iterable<?> items)) throw new IllegalStateException("Unsupported bone item collection");
                for (Object stack : items) add("ModelEngine", stack, output);
            }
        }
    }

    private static void collectBetterModel(Map<String, CustomItemDescriptor> output, Set<String> issues) {
        Plugin provider = Bukkit.getPluginManager().getPlugin("BetterModel");
        if (provider == null || !provider.isEnabled()) return;
        try {
            ClassLoader loader = provider.getClass().getClassLoader();
            Class<?> api = Class.forName("kr.toxicity.model.api.BetterModel", false, loader);
            Object registry = api.getMethod("models").invoke(null);
            if (!(registry instanceof Iterable<?> models)) throw new IllegalStateException("Unsupported model registry");
            for (Object model : models) {
                try (var groups = (java.util.stream.Stream<?>) model.getClass().getMethod("flatten").invoke(model)) {
                    for (Object group : groups.toList()) {
                        Object transformed = group.getClass().getMethod("getItemStack").invoke(group);
                        Object platformItem = transformed.getClass().getMethod("itemStack").invoke(transformed);
                        Object stack = platformItem.getClass().getMethod("source").invoke(platformItem);
                        add("BetterModel", stack, output);
                    }
                }
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            issue(issues, "BetterModel model registry could not be read: " + describe(failure));
        }
    }

    private static void add(String provider, Object possibleStack, Map<String, CustomItemDescriptor> output) {
        ItemStack stack = unwrapStack(possibleStack);
        String key = key(stack);
        if (key == null) return;
        ItemMeta meta = stack.getItemMeta();
        Optional<String> model = itemModel(meta);
        OptionalInt customModelData = meta.hasCustomModelData()
                ? OptionalInt.of(meta.getCustomModelData()) : OptionalInt.empty();
        if (model.isEmpty() && customModelData.isEmpty()) return;
        String base = stack.getType().getKey().toString();
        String display = legacyDisplayName(meta, base);
        CustomItemDescriptor descriptor = new CustomItemDescriptor(provider, base, model, customModelData, display,
                equipment(stack, meta), use(stack, meta));
        output.merge(key, descriptor, (first, next) -> first.use().isPresent() || next.use().isEmpty() ? first
                : new CustomItemDescriptor(first.provider(), first.baseItem(), first.itemModel(), first.customModelData(),
                        first.displayName(), first.equipment(), next.use()));
    }

    /** Returns the mapping key of a custom stack, or null when it has no custom model. */
    public static String key(ItemStack stack) {
        if (stack == null || stack.getType().isAir() || !stack.hasItemMeta()) return null;
        ItemMeta meta = stack.getItemMeta();
        Optional<String> model = itemModel(meta);
        OptionalInt data = meta.hasCustomModelData() ? OptionalInt.of(meta.getCustomModelData()) : OptionalInt.empty();
        if (model.isEmpty() && data.isEmpty()) return null;
        return stack.getType().getKey() + "|" + model.orElse("") + "|" + (data.isPresent() ? data.getAsInt() : "");
    }

    /** Returns the mapping key of a collected descriptor. */
    public static String key(CustomItemDescriptor descriptor) {
        return descriptor.baseItem() + '|' + descriptor.itemModel().orElse("") + '|'
                + (descriptor.customModelData().isPresent() ? descriptor.customModelData().getAsInt() : "");
    }

    static Optional<CustomItemDescriptor.Use> use(ItemStack stack, ItemMeta meta) {
        try {
            Object consumable = useComponent(stack, meta, "CONSUMABLE", "hasConsumable", "getConsumable");
            Object food = useComponent(stack, meta, "FOOD", "hasFood", "getFood");
            if (consumable == null && food == null) return Optional.empty();
            return Optional.of(convertUse(consumable, food));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return Optional.empty();
        }
    }

    private static Object useComponent(ItemStack stack, ItemMeta meta, String type, String has, String get) {
        try {
            Object component = paperData(stack, type);
            if (component != null) return component;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            // Older servers may only expose the metadata API.
        }
        try {
            return meta != null && Boolean.TRUE.equals(firstResult(meta, has)) ? firstResult(meta, get) : null;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return null;
        }
    }

    static CustomItemDescriptor.Use convertUse(Object consumable, Object food) throws ReflectiveOperationException {
        Object seconds = consumable == null ? null : firstResult(consumable, "consumeSeconds", "getConsumeSeconds");
        Object animation = consumable == null ? null : firstResult(consumable, "animation", "getAnimation");
        Object nutrition = food == null ? null : firstResult(food, "nutrition", "getNutrition");
        Object saturation = food == null ? null : firstResult(food, "saturation", "getSaturation");
        Object always = food == null ? null : firstResult(food, "canAlwaysEat", "isCanAlwaysEat");
        return new CustomItemDescriptor.Use(seconds instanceof Number n ? OptionalDouble.of(n.doubleValue()) : OptionalDouble.empty(),
                animation instanceof Enum<?> e ? Optional.of(e.name().toLowerCase(Locale.ROOT)) : Optional.empty(),
                nutrition instanceof Number n ? OptionalInt.of(n.intValue()) : OptionalInt.empty(),
                saturation instanceof Number n ? OptionalDouble.of(n.doubleValue()) : OptionalDouble.empty(),
                Boolean.TRUE.equals(always), consumable != null, food != null);
    }

    /**
     * Where the item is worn and the equipment asset drawn there. Paper's data components include the base item's
     * own (a custom chainmail helmet keeps chainmail's asset unless the provider replaces it); Spigot's item meta only
     * knows a provider's own {@code equippable}. Servers before 1.21.2 have neither: their items stay without one.
     */
    static Optional<CustomItemDescriptor.Equipment> equipment(ItemStack stack, ItemMeta meta) {
        try {
            Object equippable = paperEquippable(stack);
            if (equippable == null && meta != null && Boolean.TRUE.equals(call(meta, "hasEquippable"))) {
                equippable = call(meta, "getEquippable");
            }
            if (equippable == null) return Optional.empty();
            Object slot = firstResult(equippable, "slot", "getSlot");
            if (!(slot instanceof Enum<?> value)) return Optional.empty();
            String name = switch (value.name()) {
                case "HEAD" -> "head";
                case "CHEST" -> "chest";
                case "LEGS" -> "legs";
                case "FEET" -> "feet";
                case "BODY" -> "body";
                default -> null;
            };
            if (name == null) return Optional.empty();
            Object asset = firstResult(equippable, "assetId", "getAssetId", "getModel");
            Optional<String> assetId = Optional.empty();
            if (asset != null) {
                Object text = asset instanceof NamespacedKey key ? key.toString() : firstResult(asset, "asString");
                String id = String.valueOf(text == null ? asset : text);
                if (id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+") && id.length() <= 256) assetId = Optional.of(id);
            }
            return Optional.of(new CustomItemDescriptor.Equipment(name, assetId, dye(stack, meta)));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return Optional.empty();
        }
    }

    /** The dye colour of a dyed item (leather): Paper's dyed_color component, or Spigot's leather meta. */
    private static OptionalInt dye(ItemStack stack, ItemMeta meta) {
        try {
            Object dyed = paperData(stack, "DYED_COLOR");
            Object colour = dyed == null ? null : firstResult(dyed, "color");
            if (colour instanceof org.bukkit.Color value) return OptionalInt.of(value.asRGB());
            if (meta instanceof org.bukkit.inventory.meta.LeatherArmorMeta leather
                    && !Boolean.FALSE.equals(firstResult(leather, "isDyed"))) {
                int rgb = leather.getColor().asRGB();
                // Spigot reports undyed leather as this default colour.
                if (rgb != 0xA06540) return OptionalInt.of(rgb);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            // No dye information on this server version: the layers keep their undyed colour.
        }
        return OptionalInt.empty();
    }

    private static final Map<String, Object> PAPER_TYPES = new java.util.concurrent.ConcurrentHashMap<>();

    /** A Paper data component of the stack (its own or its item's default), or null without Paper's API. */
    private static Object paperData(ItemStack stack, String component) throws ReflectiveOperationException {
        if (paperEquippable(stack) == null && getData == null) return null;
        Object type = PAPER_TYPES.computeIfAbsent(component, name -> {
            try {
                Class<?> types = Class.forName("io.papermc.paper.datacomponent.DataComponentTypes", false,
                        stack.getClass().getClassLoader());
                return types.getField(name).get(null);
            } catch (ReflectiveOperationException | LinkageError missing) {
                return Boolean.FALSE;
            }
        });
        if (type == Boolean.FALSE || !getData.getParameterTypes()[0].isInstance(type)) return null;
        return getData.invoke(stack, type);
    }

    /** ItemsAdder's own statement that its items are loaded; versions without it count as loaded. */
    static boolean itemsAdderLoaded(Plugin provider) {
        try {
            Class<?> api = Class.forName("dev.lone.itemsadder.api.ItemsAdder", false, provider.getClass().getClassLoader());
            return !Boolean.FALSE.equals(api.getMethod("areItemsLoaded").invoke(null));
        } catch (java.lang.reflect.InvocationTargetException | RuntimeException failing) {
            // ItemsAdder throws from its API while it is still starting.
            return false;
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            return true;
        }
    }

    private static volatile Object equippableType;
    private static volatile Method getData;

    private static Object paperEquippable(ItemStack stack) throws ReflectiveOperationException {
        if (equippableType == null) {
            Class<?> types;
            try {
                types = Class.forName("io.papermc.paper.datacomponent.DataComponentTypes", false, stack.getClass().getClassLoader());
            } catch (ClassNotFoundException notPaper) {
                return null;
            }
            Object type = types.getField("EQUIPPABLE").get(null);
            Method method = null;
            for (Method candidate : ItemStack.class.getMethods()) {
                if (candidate.getName().equals("getData") && candidate.getParameterCount() == 1
                        && candidate.getParameterTypes()[0].isInstance(type)) method = candidate;
            }
            if (method == null) return null;
            getData = method;
            equippableType = type;
        }
        return getData.invoke(stack, equippableType);
    }

    private static Object call(Object target, String name) throws ReflectiveOperationException {
        Method method = target.getClass().getMethod(name);
        method.setAccessible(true);
        return method.invoke(target);
    }

    private static Object firstResult(Object target, String... names) throws ReflectiveOperationException {
        for (String name : names) {
            try {
                return call(target, name);
            } catch (NoSuchMethodException next) {
                // The API names this differently on this server version.
            }
        }
        return null;
    }

    private static volatile Method getItemModel;

    private static Optional<String> itemModel(ItemMeta meta) {
        try {
            // Looked up on the API interface: the server's meta classes are not all public, and a method found on a
            // non-public class cannot be invoked (plain items lost their item model this way on 1.21.4).
            Method method = getItemModel;
            if (method == null) getItemModel = method = ItemMeta.class.getMethod("getItemModel");
            Object value = method.invoke(meta);
            if (value instanceof NamespacedKey key) return Optional.of(key.toString());
            if (value != null) return Optional.of(value.toString());
        } catch (ReflectiveOperationException ignored) {
            // Older servers expose only legacy custom model data.
        }
        return Optional.empty();
    }

    @SuppressWarnings("deprecation") // Kept as the cross-platform Spigot/Paper string representation.
    private static String legacyDisplayName(ItemMeta meta, String fallback) {
        return meta.hasDisplayName() ? meta.getDisplayName() : fallback;
    }

    private static ItemStack unwrapStack(Object value) {
        if (value instanceof ItemStack stack) return stack;
        if (value == null) return null;
        for (String methodName : List.of("getItemStack", "build", "buildBukkitItem")) {
            try {
                Method method = value.getClass().getMethod(methodName);
                // Public methods of a provider's non-public implementation class need this to be invoked.
                if (!java.lang.reflect.Modifier.isPublic(method.getDeclaringClass().getModifiers())) method.setAccessible(true);
                Object result = method.invoke(value);
                if (result instanceof ItemStack stack) return stack;
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // Try the next stable provider shape.
            }
        }
        return null;
    }

    private static void issue(Set<String> issues, String message) {
        if (issues.size() < MAX_REPORTED_PROVIDER_ISSUES) {
            issues.add(message);
        } else if (issues.size() == MAX_REPORTED_PROVIDER_ISSUES) {
            issues.add("Additional provider API issues were suppressed after " + MAX_REPORTED_PROVIDER_ISSUES + " entries.");
        }
    }

    private static String describe(Throwable failure) {
        Throwable current = failure;
        while (current.getCause() != null) current = current.getCause();
        String message = current.getMessage();
        return current.getClass().getSimpleName() + (message == null || message.isBlank() ? "" : ": " + message);
    }

    /**
     * @param issues  incomplete provider discovery (strict conversion refuses to publish on these)
     * @param notices other plugins' broken state that only costs a few items (logged, never blocking)
     */
    public record CollectionResult(List<CustomItemDescriptor> items, List<String> issues, List<String> notices,
                                   Map<String, CustomItemDescriptor.Equipment> baseEquipment) {
        public CollectionResult {
            items = List.copyOf(items);
            issues = List.copyOf(issues);
            notices = List.copyOf(notices);
            baseEquipment = baseEquipment == null ? Map.of() : Map.copyOf(baseEquipment);
        }

        public CollectionResult(List<CustomItemDescriptor> items, List<String> issues, List<String> notices) {
            this(items, issues, notices, Map.of());
        }

        public CollectionResult(List<CustomItemDescriptor> items, List<String> issues) {
            this(items, issues, List.of(), Map.of());
        }
    }

    private record ProviderProbe(String name, String className, List<String> registryMethods, List<String> itemMethods) {
        void collect(Map<String, CustomItemDescriptor> output, Set<String> issues, Set<String> notices) {
            Plugin provider = Bukkit.getPluginManager().getPlugin(name);
            if (provider == null || !provider.isEnabled()) return;
            try {
                if (name.equals("ItemsAdder") && !itemsAdderLoaded(provider)) {
                    // Its registry is empty or failing until then; a build now would drop every item's details.
                    issue(issues, "ItemsAdder has not loaded its items yet");
                    return;
                }
                Class<?> api = Class.forName(className, false, provider.getClass().getClassLoader());
                Method registry = findStaticMethod(api, registryMethods);
                if (registry == null) {
                    issue(issues, name + " API mismatch: no supported item registry method on " + className);
                    return;
                }
                Object registryValue = registry.invoke(null);
                List<?> ids = ProviderRegistryEntries.ids(registryValue).orElse(null);
                if (ids == null) {
                    issue(issues, name + " API mismatch: " + registry.getName() +
                            " did not return a map, collection, iterable, iterator, stream, or array");
                    return;
                }
                Method itemMethod = findStaticMethod(api, itemMethods, String.class);
                if (itemMethod == null) {
                    issue(issues, name + " API mismatch: no supported item lookup method on " + className);
                    return;
                }
                // One item the provider cannot build (a broken item configuration) must not stop every build: its
                // pack files still describe it. Only a provider that builds none of its items is incomplete.
                List<String> failed = new ArrayList<>();
                String firstFailure = null;
                for (Object id : ids) {
                    try {
                        Object providerItem = itemMethod.invoke(null, String.valueOf(id));
                        ItemStack stack = unwrapStack(providerItem);
                        if (providerItem != null && stack == null) {
                            failed.add(String.valueOf(id));
                            if (firstFailure == null) firstFailure = "returned unsupported type " + providerItem.getClass().getName();
                        } else {
                            add(name, stack, output);
                        }
                    } catch (ReflectiveOperationException | LinkageError failure) {
                        failed.add(String.valueOf(id));
                        if (firstFailure == null) firstFailure = "could not be read: " + describe(failure);
                    }
                }
                if (!failed.isEmpty() && failed.size() == ids.size()) {
                    issue(issues, name + " built none of its " + ids.size() + " items; item " + failed.getFirst() + " " + firstFailure);
                } else if (!failed.isEmpty()) {
                    notices.add(name + " could not build " + failed.size() + " of its items, which keep only what their pack files"
                            + " describe: " + String.join(", ", failed.subList(0, Math.min(5, failed.size())))
                            + (failed.size() > 5 ? ", ..." : "") + " (" + failed.getFirst() + " " + firstFailure + ")");
                }
            } catch (ClassNotFoundException failure) {
                issue(issues, name + " is enabled but its public API class is unavailable: " + className);
            } catch (ReflectiveOperationException | LinkageError failure) {
                issue(issues, name + " public API probe failed: " + describe(failure));
            }
        }

        private static Method findStaticMethod(Class<?> api, List<String> candidates, Class<?>... arguments) {
            for (String candidate : candidates) {
                try {
                    Method method = api.getMethod(candidate, arguments);
                    if (Modifier.isStatic(method.getModifiers())) return method;
                } catch (NoSuchMethodException ignored) { }
            }
            return null;
        }
    }
}
