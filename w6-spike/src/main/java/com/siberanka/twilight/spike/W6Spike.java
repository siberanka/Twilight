/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.spike;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Husk;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.player.PlayerInputEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;
import org.cloudburstmc.math.vector.Vector3f;
import org.geysermc.geyser.api.GeyserApi;
import org.geysermc.geyser.api.connection.GeyserConnection;
import org.geysermc.geyser.api.entity.custom.CustomEntityDefinition;
import org.geysermc.geyser.api.entity.data.GeyserEntityDataTypes;
import org.geysermc.geyser.api.entity.data.types.Hitbox;
import org.geysermc.geyser.api.entity.property.GeyserEntityProperty;
import org.geysermc.geyser.api.entity.property.type.GeyserBooleanEntityProperty;
import org.geysermc.geyser.api.entity.property.type.GeyserFloatEntityProperty;
import org.geysermc.geyser.api.entity.property.type.GeyserIntEntityProperty;
import org.geysermc.geyser.api.entity.property.type.GeyserStringEnumProperty;
import org.geysermc.geyser.api.entity.type.GeyserEntity;
import org.geysermc.geyser.api.event.EventBus;
import org.geysermc.geyser.api.event.EventRegistrar;
import org.geysermc.geyser.api.event.java.ServerSpawnEntityEvent;
import org.geysermc.geyser.api.event.lifecycle.GeyserDefineEntitiesEvent;
import org.geysermc.geyser.api.event.lifecycle.GeyserDefineEntityPropertiesEvent;
import org.geysermc.geyser.api.event.lifecycle.GeyserPostReloadEvent;
import org.geysermc.geyser.api.util.Identifier;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * W6 P0 spike (dev only). Registers hand-made Bedrock custom entities through Geyser's public API, swaps chosen Java
 * entities to them at spawn and offers /w6 commands to drive properties, entity data, hits, interaction and mounts.
 * Everything is logged with the prefix "W6 " so the live runs can be audited from the server log.
 */
public final class W6Spike extends JavaPlugin implements Listener {
    /** preSpawn property updates: immediate (as first tried) or batched; switch with -Dw6.immediate=true. */
    static final boolean PRESPAWN_IMMEDIATE = Boolean.getBoolean("w6.immediate");
    static final String TEST = "twilight:m_test", BIG = "twilight:m_big";
    /** Definitions by identifier, kept for the swap. */
    private final Map<String, CustomEntityDefinition> definitions = new ConcurrentHashMap<>();
    /** Property handles of {@code twilight:m_test} (and the clones) by short name. */
    private final Map<String, GeyserEntityProperty<?>> properties = new ConcurrentHashMap<>();
    /** Handles are bound to one entity identifier: key is "<entity>|<name>". */
    private static String key(String entity, String name) { return entity + "|" + name; }
    /** Java entity UUID -> spawn spec; the Geyser thread reads it when the add-entity packet arrives. */
    private final Map<UUID, Spec> marked = new ConcurrentHashMap<>();
    private final Map<Integer, UUID> byId = new ConcurrentHashMap<>();
    private EventRegistrar registrar;
    private volatile int clones;
    private volatile int fillers;

    record Spec(String definition, Float scale, Integer anim, Integer tint, int hitbox, Float width, Float height) {}

    @Override public void onEnable() {
        getDataFolder().mkdirs();
        clones = readInt("clones.txt", 0);
        fillers = readInt("fillers.txt", 0);
        getServer().getPluginManager().registerEvents(this, this);
        if (Bukkit.getPluginManager().getPlugin("Geyser-Spigot") == null) {
            getLogger().warning("W6 Geyser-Spigot is not installed; spike entities cannot be defined.");
            return;
        }
        registrar = EventRegistrar.of(this);
        subscribe(GeyserDefineEntitiesEvent.class, this::define);
        subscribe(GeyserDefineEntityPropertiesEvent.class, this::defineProperties);
        subscribe(ServerSpawnEntityEvent.class, this::swap);
        subscribe(GeyserPostReloadEvent.class, e -> getLogger().info("W6 Geyser reloaded; definitions now " + definitions.size()));
        getLogger().info("W6 spike enabled; clones=" + clones + " fillers=" + fillers);
    }

    private int readInt(String name, int fallback) {
        try {
            return Integer.parseInt(Files.readString(Path.of(getDataFolder().getPath(), name)).trim());
        } catch (Exception missing) {
            return fallback;
        }
    }

    /** Subscribes through reflection: Floodgate bundles an unrelocated copy of Geyser's event library. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private <T> void subscribe(Class<T> event, Consumer<T> handler) {
        try {
            EventBus<EventRegistrar> bus = GeyserApi.api().eventBus();
            Method method = EventBus.class.getMethod("subscribe", Object.class, Class.class, Consumer.class);
            method.invoke(bus, registrar, event, handler);
        } catch (ReflectiveOperationException failure) {
            getLogger().severe("W6 subscribe " + event.getSimpleName() + " failed: " + failure);
        }
    }

    // ---- definition ----

    /** P1 converter output: {@code plugins/Twilight/p1-models.json} (entity-models.json entries): ids and property layouts. */
    private final java.util.List<com.google.gson.JsonObject> p1 = new java.util.ArrayList<>();

    private void readP1() {
        p1.clear();
        try {
            com.google.gson.JsonObject root = com.google.gson.JsonParser.parseString(
                    Files.readString(Path.of(getDataFolder().getPath(), "p1-models.json"))).getAsJsonObject();
            for (var m : root.getAsJsonArray("models")) if (m.getAsJsonObject().get("mode").getAsString().equals("entity")) p1.add(m.getAsJsonObject());
        } catch (Exception missing) {
            // no P1 models: the classic spike only
        }
    }

    private void define(GeyserDefineEntitiesEvent event) {
        readP1();
        definitions.clear();
        int count = 0;
        List<String> ids = new ArrayList<>(List.of(TEST, BIG, "twilight:m_plain", "twilight:m_rcprop", "twilight:m_van", "twilight:m_mat", "twilight:m_nb", "twilight:m_pv", "twilight:m_col", "twilight:m_ov", "twilight:m_hurt"));
        for (int i = 0; i < clones; i++) ids.add("twilight:m_c" + i);
        for (var m : p1) ids.add(m.get("id").getAsString());
        if (fillers > 0) {
            ids.add("twilight:m_many");
            ids.add("twilight:m_noclient");
        }
        for (String id : ids) {
            try {
                CustomEntityDefinition definition = CustomEntityDefinition.of(id);
                event.register(definition);
                definitions.put(id, definition);
                count++;
            } catch (RuntimeException failure) {
                getLogger().severe("W6 define " + id + " failed: " + failure);
                break;
            }
        }
        getLogger().info("W6 defined " + count + " custom entity definitions (clones=" + clones + ")");
    }

    private void defineProperties(GeyserDefineEntityPropertiesEvent event) {
        properties.clear();
        for (String id : List.of(TEST, "twilight:m_rcprop", "twilight:m_pv", "twilight:m_col", "twilight:m_ov")) {
            Identifier entity = Identifier.of(id);
            try {
                put(id, "anim", event.registerIntegerProperty(entity, Identifier.of("twilight:anim"), 0, 255, 0));
                put(id, "bones", event.registerIntegerProperty(entity, Identifier.of("twilight:bones"), 0, 1023, 1023));
                put(id, "tint", event.registerIntegerProperty(entity, Identifier.of("twilight:tint"), 0, 262143, 262143));
                put(id, "ovr", event.registerIntegerProperty(entity, Identifier.of("twilight:ovr"), 0, 255, 0));
                if (id.equals(TEST)) {
                    put(id, "f0", event.registerFloatProperty(entity, Identifier.of("twilight:f0"), -1_000_000f, 1_000_000f, 0f));
                    put(id, "flag", event.registerBooleanProperty(entity, Identifier.of("twilight:flag"), false));
                    put(id, "mode", event.registerEnumProperty(entity, Identifier.of("twilight:mode"), List.of("idle", "walk", "run"), "idle"));
                    put(id, "big", event.registerIntegerProperty(entity, Identifier.of("twilight:big"), 0, 1_000_000, 0));
                    put(id, "huge", event.registerIntegerProperty(entity, Identifier.of("twilight:huge"), 0, Integer.MAX_VALUE, 0));
                }
                getLogger().info("W6 registered properties on " + id + ": " + event.properties(entity).size() + " listed");
            } catch (RuntimeException failure) {
                getLogger().severe("W6 property registration failed for " + id + ": " + failure);
            }
        }
        for (var m : p1) {
            String id = m.get("id").getAsString();
            Identifier entity = Identifier.of(id);
            try {
                for (var element : m.getAsJsonArray("properties")) {
                    var o = element.getAsJsonObject();
                    String name = o.get("name").getAsString();
                    String shortName = name.substring("twilight:".length());
                    if (o.get("type").getAsString().equals("float")) {
                        put(id, shortName, event.registerFloatProperty(entity, Identifier.of(name), (float) o.get("min").getAsDouble(),
                                (float) o.get("max").getAsDouble(), (float) o.get("default").getAsDouble()));
                    } else {
                        put(id, shortName, event.registerIntegerProperty(entity, Identifier.of(name), (int) o.get("min").getAsDouble(),
                                (int) o.get("max").getAsDouble(), (int) o.get("default").getAsDouble()));
                    }
                }
                getLogger().info("W6 P1 model " + id + " registered with " + event.properties(entity).size() + " properties");
            } catch (RuntimeException failure) {
                getLogger().severe("W6 P1 model " + id + " properties failed: " + failure);
            }
        }
        if (fillers > 0) {
            Identifier many = Identifier.of("twilight:m_many");
            int registered = 0;
            try {
                for (int i = 0; i < fillers; i++) {
                    put("twilight:m_many", "p" + i, event.registerIntegerProperty(many, Identifier.of("twilight:p" + i), 0, 1000, 0));
                    registered++;
                }
            } catch (RuntimeException failure) {
                getLogger().severe("W6 filler property #" + registered + " rejected: " + failure);
            }
            getLogger().info("W6 registered " + registered + " properties on twilight:m_many (requested " + fillers + ")");
        }
    }

    private void put(String entity, String name, GeyserEntityProperty<?> property) {
        properties.put(key(entity, name), property);
    }

    // ---- spawn swap (Geyser thread) ----

    private void swap(ServerSpawnEntityEvent event) {
        Spec spec = marked.get(event.uuid());
        getLogger().info("W6 spawn event id=" + event.entityId() + " type=" + event.entityType().identifier()
                + " original=" + (event.definition() == null ? null : event.definition().identifier()) + " marked=" + (spec != null)
                + " thread=" + Thread.currentThread().getName());
        if (spec == null) return;
        CustomEntityDefinition definition = definitions.get(spec.definition());
        if (definition == null) {
            getLogger().warning("W6 no definition " + spec.definition());
            return;
        }
        event.definition(definition);
        event.preSpawnConsumer(entity -> {
            if (spec.scale() != null) entity.override(GeyserEntityDataTypes.SCALE, spec.scale());
            if (spec.width() != null) entity.override(GeyserEntityDataTypes.WIDTH, spec.width());
            if (spec.height() != null) entity.override(GeyserEntityDataTypes.HEIGHT, spec.height());
            if (spec.hitbox() > 0) {
                // 1: 1x2 box, pivot at the box centre height; 2: same box, pivot at the feet; 3: 4x4x4 box, pivot at centre
                Hitbox box = switch (spec.hitbox()) {
                    case 1 -> Hitbox.builder().min(Vector3f.from(-0.5f, 0f, -0.5f)).max(Vector3f.from(0.5f, 2f, 0.5f)).pivot(Vector3f.from(0, 1, 0)).build();
                    case 2 -> Hitbox.builder().min(Vector3f.from(-0.5f, 0f, -0.5f)).max(Vector3f.from(0.5f, 2f, 0.5f)).pivot(Vector3f.ZERO).build();
                    default -> Hitbox.builder().min(Vector3f.from(-2f, 0f, -2f)).max(Vector3f.from(2f, 4f, 2f)).pivot(Vector3f.from(0, 2, 0)).build();
                };
                entity.override(GeyserEntityDataTypes.HITBOXES, List.of(box));
            }
            if (spec.anim() != null) setProp(entity, "anim", spec.anim(), PRESPAWN_IMMEDIATE);
            if (spec.tint() != null) setProp(entity, "tint", spec.tint(), PRESPAWN_IMMEDIATE);
            getLogger().info("W6 pre-spawn applied for uuid " + event.uuid() + " def=" + entity.definition().identifier()
                    + " props=" + entity.definition().properties().size());
        });
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private boolean setProp(GeyserEntity entity, String name, Object value) {
        return setProp(entity, name, value, !IMMEDIATE_OFF);
    }

    /** Spike switch: preSpawn property updates with immediate=false (see findings). */
    static final boolean IMMEDIATE_OFF = Boolean.getBoolean("w6.batched");

    @SuppressWarnings({"unchecked", "rawtypes"})
    private boolean setProp(GeyserEntity entity, String name, Object value, boolean immediate) {
        GeyserEntityProperty property = properties.get(key(entity.definition().identifier().toString(), name));
        if (property == null) return false;
        try {
            Object converted = switch (property) {
                case GeyserIntEntityProperty ignored -> ((Number) value).intValue();
                case GeyserFloatEntityProperty ignored -> ((Number) value).floatValue();
                case GeyserBooleanEntityProperty ignored -> value instanceof Boolean b ? b : Boolean.parseBoolean(String.valueOf(value));
                case GeyserStringEnumProperty ignored -> String.valueOf(value);
                default -> value;
            };
            entity.updatePropertiesBatched(updater -> updater.update(property, converted), immediate);
            return true;
        } catch (RuntimeException failure) {
            getLogger().warning("W6 property " + name + "=" + value + " rejected: " + failure);
            return false;
        }
    }

    // ---- commands ----

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        try {
            run(sender, args);
        } catch (RuntimeException failure) {
            getLogger().warning("W6 command failed: " + failure);
        }
        return true;
    }

    private Player target(CommandSender sender, String name) {
        if (name != null) return Bukkit.getPlayerExact(name);
        return sender instanceof Player player ? player : Bukkit.getOnlinePlayers().stream().findFirst().orElse(null);
    }

    private void run(CommandSender sender, String[] a) {
        switch (a.length == 0 ? "" : a[0]) {
            // spawn <def> <base> <player> [dx dz] [key=value ...]  keys: scale anim tint hitbox width height inv name
            case "spawn" -> {
                Player at = target(sender, a.length > 3 ? a[3] : null);
                if (at == null) { getLogger().warning("W6 no player"); return; }
                Map<String, String> options = options(a, 4);
                Location where = at.getLocation().add(Double.parseDouble(options.getOrDefault("dx", "0")), 0,
                        Double.parseDouble(options.getOrDefault("dz", "3")));
                spawn(a[1], a[2], where, options);
            }
            // grid <count> <def> <base> <player> [spacing]
            case "grid" -> {
                Player at = target(sender, a.length > 4 ? a[4] : null);
                int count = Integer.parseInt(a[1]);
                double spacing = a.length > 5 ? Double.parseDouble(a[5]) : 2.5;
                int side = (int) Math.ceil(Math.sqrt(count));
                Location origin = at.getLocation().add(-side * spacing / 2, 0, 4);
                for (int i = 0; i < count; i++) {
                    Location where = origin.clone().add((i % side) * spacing, 0, (i / side) * spacing);
                    spawn(a[2], a[3], where, Map.of("anim", String.valueOf(i % 16), "quiet", "1"));
                }
                getLogger().info("W6 grid spawned " + count);
            }
            // prop <id|all> <name> <value>
            case "prop" -> forEntities(a[1], (player, entity) -> {
                boolean ok = setProp(entity, a[2], parse(a[3]));
                getLogger().info("W6 prop " + a[2] + "=" + a[3] + " id=" + entity.javaId() + " viewer=" + player.getName() + " ok=" + ok);
            });
            // data <id|all> <scale|width|height|hitbox|clearhitbox|seat> <value...>
            case "data" -> forEntities(a[1], (player, entity) -> {
                switch (a[2]) {
                    case "scale" -> entity.override(GeyserEntityDataTypes.SCALE, Float.parseFloat(a[3]));
                    case "width" -> entity.override(GeyserEntityDataTypes.WIDTH, Float.parseFloat(a[3]));
                    case "height" -> entity.override(GeyserEntityDataTypes.HEIGHT, Float.parseFloat(a[3]));
                    case "hitbox" -> entity.override(GeyserEntityDataTypes.HITBOXES, List.of(Hitbox.builder()
                            .min(Vector3f.from(Float.parseFloat(a[3]), Float.parseFloat(a[4]), Float.parseFloat(a[5])))
                            .max(Vector3f.from(Float.parseFloat(a[6]), Float.parseFloat(a[7]), Float.parseFloat(a[8])))
                            .pivot(Vector3f.ZERO).build()));
                    case "nohitbox" -> entity.override(GeyserEntityDataTypes.HITBOXES, List.of());
                    case "resethitbox" -> entity.override(GeyserEntityDataTypes.HITBOXES, null);
                    case "seat" -> entity.override(GeyserEntityDataTypes.SEAT_OFFSET,
                            Vector3f.from(Float.parseFloat(a[3]), Float.parseFloat(a[4]), Float.parseFloat(a[5])));
                    default -> getLogger().warning("W6 unknown data " + a[2]);
                }
                getLogger().info("W6 data " + a[2] + " id=" + entity.javaId() + " viewer=" + player.getName()
                        + " scale=" + entity.value(GeyserEntityDataTypes.SCALE) + " w=" + entity.value(GeyserEntityDataTypes.WIDTH)
                        + " h=" + entity.value(GeyserEntityDataTypes.HEIGHT));
            });
            case "ride" -> {
                Entity vehicle = Bukkit.getEntity(byId.get(Integer.parseInt(a[1])));
                Player rider = target(sender, a.length > 2 ? a[2] : null);
                if (vehicle == null || rider == null) { getLogger().warning("W6 ride: missing vehicle or rider"); return; }
                getLogger().info("W6 ride " + rider.getName() + " -> " + vehicle.getEntityId() + " ok=" + vehicle.addPassenger(rider));
            }
            case "move" -> { // move <id> <dx> <dy> <dz> : teleports a marked entity (head rotation: yaw pitch optional)
                Entity entity = Bukkit.getEntity(byId.get(Integer.parseInt(a[1])));
                Location location = entity.getLocation().add(Double.parseDouble(a[2]), Double.parseDouble(a[3]), Double.parseDouble(a[4]));
                if (a.length > 6) { location.setYaw(Float.parseFloat(a[5])); location.setPitch(Float.parseFloat(a[6])); }
                entity.teleport(location);
            }
            case "look" -> { // look <id> <yaw> <pitch>: head rotation only (living entities)
                Entity entity = Bukkit.getEntity(byId.get(Integer.parseInt(a[1])));
                entity.setRotation(Float.parseFloat(a[2]), Float.parseFloat(a[3]));
                if (entity instanceof LivingEntity living) living.setBodyYaw(Float.parseFloat(a[2]) + (a.length > 4 ? Float.parseFloat(a[4]) : 0));
            }
            case "hurt" -> { // hurt <id> [amount]: server damage (no attacker)
                Entity entity = Bukkit.getEntity(byId.get(Integer.parseInt(a[1])));
                if (entity instanceof LivingEntity living) living.damage(a.length > 2 ? Double.parseDouble(a[2]) : 1.0);
            }
            case "kill" -> {
                for (UUID uuid : new ArrayList<>(marked.keySet())) {
                    Entity entity = Bukkit.getEntity(uuid);
                    if (entity != null) entity.remove();
                }
                marked.clear();
                byId.clear();
                getLogger().info("W6 killed all spike entities");
            }
            case "status" -> getLogger().info("W6 status definitions=" + definitions.size() + " properties=" + properties.size()
                    + " marked=" + marked.size() + " bedrock=" + Bukkit.getOnlinePlayers().stream()
                    .filter(p -> (GeyserApi.api().connectionByUuid(p.getUniqueId()) != null)).map(Player::getName).toList());
            default -> getLogger().info("W6 usage: spawn|grid|prop|data|ride|move|look|hurt|kill|status");
        }
    }

    private static Map<String, String> options(String[] a, int from) {
        Map<String, String> map = new ConcurrentHashMap<>();
        for (int i = from; i < a.length; i++) {
            int eq = a[i].indexOf('=');
            map.put(eq < 0 ? a[i] : a[i].substring(0, eq), eq < 0 ? "1" : a[i].substring(eq + 1));
        }
        return map;
    }

    private static Object parse(String text) {
        if (text.equals("true") || text.equals("false")) return Boolean.parseBoolean(text);
        try { return Integer.parseInt(text); } catch (NumberFormatException ignored) { }
        try { return Float.parseFloat(text); } catch (NumberFormatException ignored) { }
        return text;
    }

    private void spawn(String definition, String base, Location where, Map<String, String> options) {
        String id = definition.startsWith("twilight:") ? definition : "twilight:m_" + definition;
        Spec spec = new Spec(id, floatOf(options, "scale"), intOf(options, "anim"), intOf(options, "tint"),
                intOf(options, "hitbox") == null ? 0 : intOf(options, "hitbox"), floatOf(options, "width"), floatOf(options, "height"));
        World world = where.getWorld();
        Consumer<Entity> prepare = entity -> {
            marked.put(entity.getUniqueId(), spec);
            byId.put(entity.getEntityId(), entity.getUniqueId());
            if (options.containsKey("inv")) entity.setInvisible(true);
            entity.setPersistent(false);
        };
        Entity entity = switch (base) {
            case "armor_stand", "dummy" -> world.spawn(where, ArmorStand.class, stand -> {
                stand.setBasePlate(false);
                stand.setArms(false);
                stand.setGravity(false);
                prepare.accept(stand);
            });
            case "husk" -> world.spawn(where, Husk.class, husk -> {
                husk.setAI(false);
                husk.setSilent(true);
                husk.setGravity(false);
                husk.setShouldBurnInDay(false);
                var health = husk.getAttribute(Attribute.MAX_HEALTH);
                if (health != null) health.setBaseValue(1000);
                husk.setHealth(1000);
                prepare.accept(husk);
            });
            case "interaction" -> world.spawn(where, Interaction.class, interaction -> {
                interaction.setInteractionWidth(Float.parseFloat(options.getOrDefault("iw", "1")));
                interaction.setInteractionHeight(Float.parseFloat(options.getOrDefault("ih", "2")));
                interaction.setResponsive(true);
                prepare.accept(interaction);
            });
            default -> throw new IllegalArgumentException("base " + base);
        };
        if (base.equals("dummy")) {
            // Bedrock-only dummy: the entity is never sent to Java players.
            for (Player player : Bukkit.getOnlinePlayers()) hideFromJava(player, entity);
            dummies.add(entity.getUniqueId());
        }
        if (!options.containsKey("quiet")) {
            getLogger().info("W6 spawned id=" + entity.getEntityId() + " uuid=" + entity.getUniqueId() + " def=" + id + " base=" + base);
        }
    }

    private final List<UUID> dummies = new java.util.concurrent.CopyOnWriteArrayList<>();

    private void hideFromJava(Player player, Entity entity) {
        if (!(GeyserApi.api().connectionByUuid(player.getUniqueId()) != null)) player.hideEntity(this, entity);
    }

    @EventHandler public void onJoin(PlayerJoinEvent event) {
        for (UUID uuid : dummies) {
            Entity entity = Bukkit.getEntity(uuid);
            if (entity != null) hideFromJava(event.getPlayer(), entity);
        }
    }

    private static Float floatOf(Map<String, String> options, String key) {
        return options.containsKey(key) ? Float.valueOf(options.get(key)) : null;
    }

    private static Integer intOf(Map<String, String> options, String key) {
        return options.containsKey(key) ? Integer.valueOf(options.get(key)) : null;
    }

    private interface Visit {
        void accept(Player viewer, GeyserEntity entity);
    }

    /** Applies {@code visit} for every Bedrock viewer, on that connection's own thread through Geyser. */
    private void forEntities(String which, Visit visit) {
        List<Integer> ids = new ArrayList<>();
        if (which.equals("all")) ids.addAll(byId.keySet());
        else ids.add(Integer.parseInt(which));
        for (Player player : Bukkit.getOnlinePlayers()) {
            GeyserConnection connection = GeyserApi.api().connectionByUuid(player.getUniqueId());
            if (connection == null) continue;
            for (int id : ids) {
                connection.entities().entityByJavaId(id).thenAccept(entity -> {
                    if (entity == null) getLogger().info("W6 entity " + id + " unknown to " + player.getName());
                    else visit.accept(player, entity);
                });
            }
        }
    }

    // ---- evidence listeners ----

    private boolean ours(Entity entity) {
        return entity != null && marked.containsKey(entity.getUniqueId());
    }

    @EventHandler public void onDamage(EntityDamageByEntityEvent event) {
        if (!ours(event.getEntity())) return;
        Entity damager = event.getDamager();
        Entity shooter = damager instanceof org.bukkit.entity.Projectile projectile && projectile.getShooter() instanceof Entity e ? e : null;
        getLogger().info("W6 HIT entity=" + event.getEntity().getEntityId() + " damager=" + damager.getType() + "/" + damager.getName()
                + (shooter == null ? "" : " shooter=" + shooter.getName()) + " cause=" + event.getCause() + " damage=" + event.getDamage());
        if (event.getEntity() instanceof ArmorStand) event.setCancelled(true);
    }

    @EventHandler public void onInteractAt(PlayerInteractAtEntityEvent event) {
        if (ours(event.getRightClicked())) getLogger().info("W6 INTERACT_AT entity=" + event.getRightClicked().getEntityId()
                + " player=" + event.getPlayer().getName() + " hand=" + event.getHand() + " pos=" + event.getClickedPosition());
    }

    @EventHandler public void onInteract(PlayerInteractEntityEvent event) {
        if (ours(event.getRightClicked()) && !(event instanceof PlayerInteractAtEntityEvent)) {
            getLogger().info("W6 INTERACT entity=" + event.getRightClicked().getEntityId() + " player=" + event.getPlayer().getName());
        }
    }

    @EventHandler public void onInput(PlayerInputEvent event) {
        var input = event.getInput();
        getLogger().info("W6 INPUT " + event.getPlayer().getName() + " fwd=" + input.isForward() + " back=" + input.isBackward()
                + " left=" + input.isLeft() + " right=" + input.isRight() + " jump=" + input.isJump() + " sneak=" + input.isSneak()
                + " sprint=" + input.isSprint() + " vehicle=" + (event.getPlayer().getVehicle() == null ? "none"
                : event.getPlayer().getVehicle().getEntityId()));
    }

    @EventHandler public void onMount(EntityMountEvent event) {
        if (ours(event.getMount())) getLogger().info("W6 MOUNT " + event.getEntity().getName() + " on " + event.getMount().getEntityId());
    }

    @EventHandler public void onDismount(EntityDismountEvent event) {
        if (ours(event.getDismounted())) getLogger().info("W6 DISMOUNT " + event.getEntity().getName() + " from "
                + event.getDismounted().getEntityId() + " cancellable=" + event.isCancellable());
    }
}
