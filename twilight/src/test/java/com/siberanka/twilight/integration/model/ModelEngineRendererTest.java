/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ModelEngineRendererTest {
    @Test
    void restoredRendererUsesItsActualDisplaysBeforeThePivotHasPassengers() {
        var restored = new Renderer(Map.of("arm", new Bone(Map.of(0, new Display(82), 1, new Display(83)))),
                Map.of("hand", new Bone(Map.of(0, new Display(84)))), new Pivot(List.of()));
        assertEquals(Set.of(82, 83, 84), ModelEngineSource.rendererBoneIds(restored));
    }

    @Test
    void aRendererWithoutDisplayDataCanStillSupplyLinkedIdsThroughItsPivot() {
        var renderer = new Renderer(Map.of(), Map.of(), new Pivot(List.of(7, 8, -1)));
        assertEquals(Set.of(7, 8), ModelEngineSource.rendererBoneIds(renderer));
    }

    @Test
    void p5gBoundsStayOnTheScaledBlueprintEvenWithASmallerTracker() {
        var snapshot = ModelEngineSource.snapshot(new Modeled(), new org.bukkit.util.BoundingBox(0, 0, 0, 1, 2, 1));
        assertEquals(3f, snapshot.hitboxWidth());
        assertEquals(4.5f, snapshot.hitboxHeight());
    }

    @Test
    void bothCloudPivotsUseExactRendererIdentities() {
        var hitbox = new Hitbox();
        var pivot = new Pivot(List.of());
        var renderer = new Renderer(Map.of(), Map.of(), pivot);
        assertEquals(List.of(new ModelWire.Target(80, pivot.getUuid()), new ModelWire.Target(90, hitbox.getPivotUuid())),
                ModelEngineSource.pivots(renderer, hitbox));
    }

    public record Modeled() {
        public Map<String, TestModel> getModels() { return Map.of("knight", new TestModel()); }
    }

    public record TestModel() {
        public Blueprint getBlueprint() { return new Blueprint(); }
        public Dimension getHitboxScale() { return new Dimension(1.5f); }
        public TestRenderer getModelRenderer() { return new TestRenderer(); }
    }

    public record TestRenderer() {
        public Hitbox getHitbox() { return new Hitbox(); }
    }

    public record Blueprint() {
        public String getName() { return "knight"; }
        public Blueprint getMainHitbox() { return this; }
        public double getWidth() { return 2; }
        public double getHeight() { return 3; }
    }

    public record Hitbox() {
        public int getHitboxId() { return 91; }
        public java.util.UUID getHitboxUuid() { return new java.util.UUID(0, 91); }
        public int getPivotId() { return 90; }
        public java.util.UUID getPivotUuid() { return new java.util.UUID(0, 90); }
        public Dimension getWidth() { return new Dimension(1); }
        public Dimension getHeight() { return new Dimension(1); }
    }

    public record Renderer(Map<String, Bone> rendered, Map<String, Bone> queued, Pivot pivot) {
        public Map<String, Bone> getRendered() { return rendered; }
        public Map<String, Bone> getSpawnQueue() { return queued; }
        public Pivot getPivot() { return pivot; }
    }

    public record Bone(Map<Integer, Display> displays) {
        public Map<Integer, Display> getModel() { return displays; }
    }

    public record Display(int id) {
        public int getId() { return id; }
    }

    public record Pivot(List<Integer> passengers) {
        public int getId() { return 80; }
        public java.util.UUID getUuid() { return new java.util.UUID(0, 80); }
        public List<Integer> getPassengers() { return passengers; }
    }

    public record Dimension(float value) {
        public float x() { return value; }
        public float get() { return value; }
    }
}

