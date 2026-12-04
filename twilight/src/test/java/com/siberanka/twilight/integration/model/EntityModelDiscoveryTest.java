/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class EntityModelDiscoveryTest {
    private final UUID id = UUID.randomUUID();
    private final Entity carrier = stub(Entity.class, (proxy, method, args) -> switch (method.getName()) {
        case "getUniqueId" -> id;
        case "isValid" -> true;
        case "getEntityId" -> 3;
        case "getType" -> org.bukkit.entity.EntityType.ARMOR_STAND;
        default -> fail("Unexpected entity access: " + method);
    });
    private ModelWire.Target lastTarget;
    private final List<ModelWire.Target> pivots = List.of(new ModelWire.Target(6, UUID.randomUUID()));
    private Object lastPivots;
    private String lastModelId;
    private java.util.Set<?> lastBones;
    private final List<UUID> marked = new ArrayList<>(), unmarked = new ArrayList<>();
    private final AtomicReference<ModelSnapshot> model = new AtomicReference<>();
    private final AtomicBoolean owned = new AtomicBoolean();
    private final Plugin owner = plugin("Twilight");
    private EntityModelRuntime runtime;
    private ModelSource source;

    private void setup(String provider, String folder) throws Exception {
        var catalog = EntityModelCatalog.parse("""
                {"models":[{"mode":"entity","id":"twilight:m_bear","source":"%s/bear.bbmodel",
                "properties":[],"animations":[],"bones":[]}]}
                """.formatted(folder));
        ModelSink sink = stub(ModelSink.class, (proxy, method, args) -> switch (method.getName()) {
            case "catalog" -> catalog;
            case "has" -> true;
            case "mark" -> {
                marked.add((UUID) args[0]);
                lastModelId = (String) args[1];
                lastTarget = args.length >= 6 ? (ModelWire.Target) args[5] : null;
                lastPivots = args.length >= 7 ? args[6] : null;
                yield null;
            }
            case "unmark", "forget" -> { unmarked.add((UUID) args[0]); yield null; }
            case "bones" -> { lastBones = (java.util.Set<?>) args[1]; yield null; }
            case "update", "reveal" -> null;
            default -> fail("Unexpected sink call: " + method);
        });
        runtime = new EntityModelRuntime(owner, sink, false, ignored -> source = new ModelSource() {
            @Override public String provider() { return folder; }
            @Override public boolean available() { return true; }
            @Override public ModelSnapshot snapshot(Entity e) {
                assertTrue(owned.get(), "Provider reads require server ownership");
                assertSame(carrier, e);
                return model.get();
            }
            @Override public void listen(Plugin plugin, Consumer<Entity> added, Consumer<Entity> removed) {}
        });
        assertTrue(runtime.attach(plugin(provider)));
    }

    @Test void mainThreadScanFindsRestoredModelsAndFindsSilentReloadsWithoutViewers() throws Exception {
        setup("BetterModel", "bettermodel");
        owned.set(true);
        World world = stub(World.class, (proxy, method, args) -> {
            assertEquals("getEntities", method.getName());
            return List.of(carrier);
        });
        runtime.scanLoaded(List.of(world));
        assertTrue(marked.isEmpty());

        model.set(snapshot("bettermodel", id));
        runtime.scanLoaded(List.of(world));
        assertEquals(List.of(id), marked);
        runtime.scanLoaded(List.of(world));
        assertEquals(List.of(id), marked, "An existing model is not published twice");
    }

    @Test void disableRemovesActorsAndReplacementCanDiscoverTheSameEntity() throws Exception {
        setup("ModelEngine", "modelengine");
        Plugin previous = plugin("ModelEngine");
        assertTrue(runtime.attach(previous));
        owned.set(true);
        model.set(snapshot("modelengine", id));
        runtime.probe(carrier);

        runtime.detachProvider(previous);
        assertEquals(List.of(id), unmarked);
        assertEquals(0, runtime.trackedCount());

        assertTrue(runtime.attach(plugin("ModelEngine")));
        runtime.probe(carrier);
        assertEquals(List.of(id, id), marked);
        assertEquals(1, runtime.entityCount());
    }

    @Test void aDisappearingHitboxReleasesTheOldActorWhileTheModelSurvives() throws Exception {
        setup("ModelEngine", "modelengine");
        owned.set(true);
        model.set(snapshot("modelengine", id));
        runtime.probe(carrier);
        assertEquals(List.of(id), marked);

        model.set(snapshot("modelengine", null));
        assertTrue(runtime.discover(carrier, source, true));
        assertEquals(List.of(id), unmarked);
        assertEquals(1, runtime.trackedCount());
        assertEquals(0, runtime.entityCount());

        UUID replacement = UUID.randomUUID();
        model.set(snapshot("modelengine", replacement));
        assertTrue(runtime.discover(carrier, source, true));
        assertEquals(List.of(id, replacement), marked);
    }

    @Test void displayModePublishesTheBaseAndRetiresTheBindingWhenTheHitboxDisappears() throws Exception {
        setup("ModelEngine", "modelengine");
        runtime.availableModels(ignored -> false);
        owned.set(true);
        UUID hitbox = UUID.randomUUID();
        model.set(snapshot("modelengine", hitbox));
        runtime.probe(carrier);

        assertEquals(List.of(hitbox), marked);
        assertEquals(ModelWire.INTERACTION, lastModelId);
        assertEquals(pivots, lastPivots);
        assertEquals(java.util.Set.of(8), lastBones);
        assertEquals(new ModelWire.Target(3, id), lastTarget);
        assertEquals(0, runtime.entityCount());

        model.set(snapshot("modelengine", null));
        assertTrue(runtime.discover(carrier, source, true));
        assertEquals(List.of(hitbox), unmarked);
    }

    @Test void restoredModelPublishesEntityBoneLinksWithoutAnAddEvent() throws Exception {
        setup("ModelEngine", "modelengine");
        owned.set(true);
        UUID hitbox = UUID.randomUUID();
        model.set(snapshot("modelengine", hitbox));
        World world = stub(World.class, (proxy, method, args) -> switch (method.getName()) {
            case "getEntities" -> List.of(carrier);
            default -> fail("Unexpected world access: " + method);
        });
        runtime.scanLoaded(List.of(world));
        assertEquals(List.of(hitbox), marked);
        assertEquals("twilight:m_bear", lastModelId);
        assertEquals(java.util.Set.of(8), lastBones);
        assertEquals(new ModelWire.Target(3, id), lastTarget);
    }

    @Test void modelEngineIndexFindsBothBaseKindsWithoutReadingTheirState() {
        var index = new java.util.concurrent.ConcurrentHashMap<UUID, EngineModel>();
        UUID syntheticId = UUID.randomUUID();
        index.put(syntheticId, new EngineModel(new EngineBase(null)));
        index.put(id, new EngineModel(new EngineBase(carrier)));
        List<ModelEngineSource.LocationModel> found = new ArrayList<>();

        var entities = new ArrayList<Entity>();
        ModelEngineSource.discoverModels(index, entities::add, found::add);

        assertEquals(1, entities.size());
        assertSame(carrier, entities.getFirst());

        assertEquals(1, found.size());
        assertEquals(syntheticId, found.getFirst().id());
        assertSame(index.get(syntheticId), found.getFirst().modeled());
    }

    public record EngineModel(EngineBase base) {
        public EngineBase getBase() { return base; }
    }

    public record EngineBase(Entity original) {
        public Entity getOriginal() { return original; }
        public Object getLocation() { return fail("Global discovery cannot read model state"); }
    }

    @Test void regionScanRechecksChunkAndEntityLoadStateBeforeReadingModels() throws Exception {
        setup("ModelEngine", "modelengine");
        model.set(snapshot("modelengine", id));
        var loaded = new AtomicBoolean(false);
        var entitiesLoaded = new AtomicBoolean(false);
        Chunk coordinate = stub(Chunk.class, (proxy, method, args) -> switch (method.getName()) {
            case "getX" -> -3;
            case "getZ" -> 8;
            default -> fail("The global chunk snapshot only supplies coordinates");
        });
        Chunk current = stub(Chunk.class, (proxy, method, args) -> switch (method.getName()) {
            case "isEntitiesLoaded" -> entitiesLoaded.get();
            case "getEntities" -> {
                assertTrue(owned.get() && entitiesLoaded.get());
                yield new Entity[]{carrier};
            }
            default -> fail("Unexpected chunk access: " + method);
        });
        World world = stub(World.class, (proxy, method, args) -> switch (method.getName()) {
            case "getLoadedChunks" -> new Chunk[]{coordinate};
            case "isChunkLoaded" -> {
                assertTrue(owned.get());
                yield loaded.get();
            }
            case "getChunkAt" -> {
                assertTrue(owned.get() && loaded.get());
                yield current;
            }
            default -> fail("Unexpected world access: " + method);
        });
        List<Runnable> queue = new ArrayList<>();
        EntityModelRuntime.ChunkScheduler scheduler = (target, x, z, action) -> {
            assertSame(world, target);
            assertEquals(-3, x);
            assertEquals(8, z);
            queue.add(action);
        };
        for (int attempt = 0; attempt < 3; attempt++) {
            owned.set(false);
            EntityModelRuntime.scheduleLoadedChunks(List.of(world), scheduler, () -> true, runtime::probe);
            assertTrue(marked.isEmpty());
            owned.set(true);
            loaded.set(attempt >= 1);
            entitiesLoaded.set(attempt == 2);
            queue.removeFirst().run();
        }
        assertEquals(List.of(id), marked);
    }

    private ModelSnapshot snapshot(String provider, UUID uuid) {
        return stub(ModelSnapshot.class, (proxy, method, args) -> switch (method.getName()) {
            case "provider" -> provider;
            case "key" -> "bear";
            case "pivots" -> provider.equals("modelengine") ? pivots : List.of();
            case "carrierUuid" -> uuid;
            case "carrierId" -> 7;
            case "boneIds" -> java.util.Set.of(8);
            case "animations" -> List.of();
            case "scale", "hitboxHeight", "hitboxWidth" -> 1f;
            case "headYaw", "headPitch", "bodyYaw" -> 0f;
            case "hurt" -> false;
            case "unsupported" -> null;
            default -> fail("Unexpected snapshot access: " + method);
        });
    }

    private static Plugin plugin(String name) {
        return stub(Plugin.class, (proxy, method, args) -> switch (method.getName()) {
            case "getName" -> name;
            case "getLogger" -> Logger.getAnonymousLogger();
            default -> fail("Unexpected plugin access: " + method);
        });
    }

    private static <T> T stub(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
    }
}
