/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

public class ProviderStatusTest {
    @Test void unreachableProviderIsReportedAndWarnedOnce() {
        List<LogRecord> records = new ArrayList<>();
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override public void publish(LogRecord record) { records.add(record); }
            @Override public void flush() {}
            @Override public void close() {}
        });
        EntityModelRuntime runtime = runtime(logger, false);
        Plugin provider = plugin("ModelEngine", logger);

        assertFalse(runtime.attach(provider));
        assertFalse(runtime.attach(provider));
        assertEquals("Model provider ModelEngine 1.2: API not reachable (class example.API not found); its models stay in display mode", runtime.report().getFirst());
        assertEquals(1, records.size());
        assertEquals(Level.WARNING, records.getFirst().getLevel());
        assertEquals("ModelEngine 1.2: API not reachable (class example.API not found); its models stay in display mode", records.getFirst().getMessage());
    }

    @Test void attachedProviderIsReported() {
        Logger logger = Logger.getAnonymousLogger();
        EntityModelRuntime runtime = runtime(logger, true);
        assertTrue(runtime.attach(plugin("ModelEngine", logger)));
        assertEquals("Model provider ModelEngine 1.2: attached", runtime.report().getFirst());
    }

    @Test void describesApiFailures() {
        assertEquals("class example.API not found", ModelEngineSource.describeApiFailure(new ClassNotFoundException("example.API")));
        assertEquals("method example.method not found", ModelEngineSource.describeApiFailure(new NoSuchMethodException("example.method")));
        assertEquals("IllegalStateException: broken", ModelEngineSource.describeApiFailure(new IllegalStateException("broken")));
        assertEquals("IllegalStateException", ModelEngineSource.describeApiFailure(new IllegalStateException()));
    }

    @Test void completeAccessorsAreNotMissing() {
        assertEquals(List.of(), ModelEngineSource.missingAccessors(new Modeled(new CompleteModel())));
    }

    @Test void missingScaleAccessorIsNamed() {
        assertEquals(List.of("ActiveModel.getScale"), ModelEngineSource.missingAccessors(new Modeled(new ModelWithoutScale())));
    }

    public static class Modeled {
        private final Object model;
        Modeled(Object model) { this.model = model; }
        public Object getBase() { return null; }
        public Map<String, Object> getModels() { return Map.of("model", model); }
        public float getYBodyRot() { return 0; }
        public float getYHeadRot() { return 0; }
        public float getXHeadRot() { return 0; }
    }

    public static class ModelWithoutScale {
        public Object getBlueprint() { return null; }
        public Object getBones() { return null; }
        public Object getHitboxScale() { return null; }
        public Object getModelRenderer() { return new Renderer(); }
        public Object getAnimationHandler() { return null; }
    }

    public static class CompleteModel extends ModelWithoutScale {
        public Object getScale() { return null; }
    }

    public static class Renderer {
        public Object getRendered() { return null; }
    }

    private static EntityModelRuntime runtime(Logger logger, boolean available) {
        ModelSink sink = stub(ModelSink.class, (proxy, method, args) -> switch (method.getName()) {
            case "liveEntities", "spawns", "removedDisplays" -> 0;
            case "spawnStats" -> "none";
            default -> fail("Unexpected sink call: " + method);
        });
        ModelSource source = new ModelSource() {
            @Override public String provider() { return "modelengine"; }
            @Override public boolean available() { return available; }
            @Override public String version() { return "1.2"; }
            @Override public String apiStatus() { return available ? "ok" : "class example.API not found"; }
            @Override public ModelSnapshot snapshot(Entity entity) { return null; }
            @Override public void listen(Plugin owner, Consumer<Entity> added, Consumer<Entity> removed) {}
        };
        return new EntityModelRuntime(plugin("Twilight", logger), sink, false, ignored -> source);
    }

    private static Plugin plugin(String name, Logger logger) {
        return stub(Plugin.class, (proxy, method, args) -> switch (method.getName()) {
            case "getName" -> name;
            case "getLogger" -> logger;
            default -> fail("Unexpected plugin call: " + method);
        });
    }

    private static <T> T stub(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
    }
}
