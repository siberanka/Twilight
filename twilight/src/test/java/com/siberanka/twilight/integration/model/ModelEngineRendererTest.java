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
    void publishedNativeDimensionsTakePriorityAndInvalidTrackerValuesUseTheBlueprint() {
        assertEquals(3.375f, ModelEngineSource.hitboxDimension(new Dimension(3.375f), 1f));
        assertEquals(1f, ModelEngineSource.hitboxDimension(new Dimension(Float.NaN), 1f));
        assertEquals(1f, ModelEngineSource.hitboxDimension(new Dimension(0f), 1f));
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
        public List<Integer> getPassengers() { return passengers; }
    }

    public record Dimension(float value) {
        public float get() { return value; }
    }
}

