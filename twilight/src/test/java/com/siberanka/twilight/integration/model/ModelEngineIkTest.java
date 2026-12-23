/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ModelEngineIkTest {
    private static final Behavior IK = new Behavior() {};

    @Test
    void inverseKinematicsIsUnsupported() {
        assertEquals("inverse-kinematics", ModelEngineSource.snapshot(new Modeled(new Bone(true, false)), null, IK).unsupported());
    }

    @Test
    void olderVersionDoesNotDetectInverseKinematics() {
        assertNull(ModelEngineSource.snapshot(new Modeled(new Bone(true, false)), null, null).unsupported());
    }

    @Test
    void boneWithoutInverseKinematicsIsSupported() {
        assertNull(ModelEngineSource.snapshot(new Modeled(new Bone(false, false)), null, IK).unsupported());
    }

    @Test
    void manualAnimatorTakesPrecedence() {
        assertEquals("manual-animator", ModelEngineSource.snapshot(new Modeled(new Bone(true, true)), null, IK).unsupported());
    }

    public interface Behavior {}

    public record Modeled(Bone bone) {
        public Map<String, Model> getModels() { return Map.of("model", new Model(bone)); }
    }

    public record Model(Bone bone) {
        public Blueprint getBlueprint() { return new Blueprint(); }
        public Map<String, Bone> getBones() { return Map.of("bone", bone); }
    }

    public record Blueprint() {
        public String getName() { return "model"; }
    }

    public record Bone(boolean ik, boolean manual) {
        public String getBoneId() { return "bone"; }
        public Object getManualAnimator() { return manual ? this : null; }
        public boolean hasBoneBehavior(Behavior behavior) { return ik && behavior == IK; }
    }
}
