package com.siberanka.twilight.proxy;

import com.siberanka.twilight.integration.model.ModelFrame;
import com.siberanka.twilight.integration.model.ModelWire;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class ModelMirrorTest {
    static final class Recorder implements ModelMirror.Target {
        final List<String> calls = new ArrayList<>();
        ModelFrame lastFrame;
        ModelWire.Target lastTarget;
        List<ModelWire.Target> lastPivots;

        @Override public void mark(String scope, UUID uuid, String modelId, String provider, String key, ModelFrame frame) { calls.add("mark " + scope + " " + modelId); }
        @Override public void mark(String scope, UUID uuid, String modelId, String provider, String key,
                                   ModelFrame frame, ModelWire.Target base) {
            lastTarget = base;
            mark(scope, uuid, modelId, provider, key, frame);
        }
        @Override public void mark(String scope, UUID uuid, String modelId, String provider, String key, ModelFrame frame,
                                   ModelWire.Target base, List<ModelWire.Target> pivots) {
            lastPivots = pivots;
            mark(scope, uuid, modelId, provider, key, frame, base);
        }
        @Override public void update(String scope, int javaId, UUID uuid, ModelFrame frame, boolean full) { calls.add("update " + scope + " " + javaId + (full ? " full" : "")); lastFrame = frame; }
        @Override public void unmark(String scope, UUID uuid, int javaId) { calls.add("unmark " + scope + " " + javaId); }
        @Override public void forget(String scope, UUID uuid) { calls.add("forget " + scope); }
        @Override public void bones(String scope, UUID uuid, Set<Integer> ids) { calls.add("bones " + ids.size()); }
        @Override public void reveal(String scope, UUID uuid) { calls.add("reveal"); }
        @Override public int clear(String scope) { calls.add("clear " + scope); return 0; }
    }

    final Recorder target = new Recorder();
    final List<ModelMirror.Refusal> refusals = new ArrayList<>();
    final AtomicLong clock = new AtomicLong(1000);
    final ModelMirror mirror = new ModelMirror(target, id -> new com.siberanka.twilight.integration.model.EntityModelCatalog.Model(
            id, "", "", "", List.of(
                    new com.siberanka.twilight.integration.model.EntityModelCatalog.Prop("twilight:a0", false, 0, 255, 0),
                    new com.siberanka.twilight.integration.model.EntityModelCatalog.Prop("twilight:hx", true, -180, 180, 0)),
            List.of(), List.of()), id -> id.equals("twilight:m_known") ? null : id.equals("twilight:m_new") ? "needs-restart" : "unknown-model",
            refusals::add, clock::get);
    final UUID uuid = UUID.randomUUID();

    ModelWire.Mark mark(String id, int javaId) {
        return new ModelWire.Mark(uuid, javaId, id, "modelengine", "bear", new ModelFrame(Map.of("twilight:a0", 1, "twilight:hx", 0.5f), 1f, 0.6f, 1.8f));
    }

    @Test
    void acceptsDisplayBindingWithoutARegisteredModelAndExpiresIt() {
        var base = new ModelWire.Target(10, UUID.randomUUID());
        var binding = new ModelWire.Mark(uuid, 42, ModelWire.INTERACTION, "modelengine", "bear",
                new ModelFrame(Map.of(), 1, 1, 1), base);
        assertTrue(mirror.apply("sky", List.of(binding)));
        assertEquals(base, target.lastTarget);
        assertEquals(1, mirror.marks("sky"));
        assertEquals(0, mirror.marks("other"));
        clock.addAndGet(300_000);
        mirror.expire();
        assertEquals(0, mirror.marks("sky"));
        assertTrue(target.calls.contains("unmark sky 42"));
    }

    @Test
    void mirrorsDisplayBoneLinksForADummyInItsBackendScope() {
        var binding = new ModelWire.Mark(uuid, 42, ModelWire.INTERACTION, "modelengine", "bear",
                new ModelFrame(Map.of(), 1, 1, 1));
        assertTrue(mirror.apply("sky", List.of(binding, new ModelWire.Bones(uuid, Set.of(40, 41)))));
        assertEquals(1, mirror.marks("sky"));
        assertEquals(0, mirror.marks("other"));
        assertTrue(target.calls.contains("bones 2"));
        assertNull(target.lastTarget);
    }

    @Test
    void aSignedModelBaselineCarriesBasePivotsAndBonesIntoTheBackendScope() {
        var base = new ModelWire.Target(12, UUID.randomUUID());
        var pivots = List.of(new ModelWire.Target(13, UUID.randomUUID()), new ModelWire.Target(14, UUID.randomUUID()));
        var existing = mark("twilight:m_known", 42);
        var binding = new ModelWire.Mark(uuid, 42, existing.modelId(), "modelengine", "bear", existing.frame(), base, pivots);
        byte[] body = ModelWire.encodeState(100, 1, List.of(binding, new ModelWire.Bones(uuid, Set.of(40, 41))), 1000);
        var key = com.siberanka.twilight.protocol.PackChannel.Key.derive("shared-key-for-model-test");
        var signed = com.siberanka.twilight.protocol.PackChannel.modelState(key, 1000, body);
        var verified = assertInstanceOf(com.siberanka.twilight.protocol.PackChannel.ModelState.class,
                com.siberanka.twilight.protocol.PackChannel.read(signed, List.of(key), 1000));
        assertTrue(mirror.apply("Sky", ModelWire.decodeState(verified.body()), verified.time()));
        assertEquals(base, target.lastTarget);
        assertEquals(pivots, target.lastPivots);
        assertEquals(1, mirror.marks("sky"));
        assertEquals(0, mirror.marks("other"));
        assertTrue(target.calls.contains("bones 2"));
    }

    @Test
    void replayAndOlderMarksCannotResurrectARemovedActor() {
        var create = new ModelWire.State(100, 1, List.of(mark("twilight:m_known", 42)));
        var remove = new ModelWire.State(100, 3, List.of(new ModelWire.Unmark(uuid, 42)));
        assertTrue(mirror.apply("sky", create, 1000));
        assertTrue(mirror.apply("sky", remove, 1000));
        assertFalse(mirror.apply("sky", create, 1000));
        assertFalse(mirror.apply("sky", new ModelWire.State(100, 2, create.ops()), 1000));
        assertEquals(0, mirror.marks("sky"));
        assertTrue(mirror.apply("sky", new ModelWire.State(200, 1, create.ops()), 1000));
        assertFalse(mirror.apply("sky", remove, 1000));
        assertEquals(1, mirror.marks("sky"));
    }

    @Test
    void aFrameOnAnotherConnectionCannotBlockTheFirstMark() {
        var frame = new ModelWire.Frame(uuid, 42, false, false, 0, 0, 0, Map.of("twilight:a0", 12));
        assertFalse(mirror.apply("sky", new ModelWire.State(100, 2, List.of(frame)), 1000));
        var baseline = new ModelWire.State(100, 1, List.of(mark("twilight:m_known", 42),
                new ModelWire.Bones(uuid, Set.of(101))));
        assertTrue(mirror.apply("sky", baseline, 1000));
        assertEquals(1, mirror.marks("sky"));
        assertTrue(target.calls.contains("bones 1"));
        assertTrue(mirror.apply("sky", new ModelWire.State(100, 3, List.of(frame)), 1000));
        assertEquals(12, target.lastFrame.values().get("twilight:a0"));
    }

    @Test
    void aFrameForANewJavaIdDoesNotBlockItsLateBaseline() {
        assertTrue(mirror.apply("sky", new ModelWire.State(100, 1, List.of(mark("twilight:m_known", 4))), 1000));
        var newFrame = new ModelWire.Frame(uuid, 9, false, false, 0, 0, 0, Map.of("twilight:a0", 12));
        assertFalse(mirror.apply("sky", new ModelWire.State(100, 3, List.of(newFrame)), 1000));
        assertTrue(mirror.apply("sky", new ModelWire.State(100, 2, List.of(mark("twilight:m_known", 9))), 1000));
        assertTrue(target.calls.contains("update sky 9 full"));
    }

    @Test
    void publisherLeaseRestoresActorsWhenShutdownHasNoCarrier() {
        assertTrue(mirror.apply("sky", new ModelWire.State(100, 1, List.of(mark("twilight:m_known", 42))), 1000));
        clock.addAndGet(10_000);
        assertTrue(mirror.apply("sky", new ModelWire.State(100, 2, List.of(new ModelWire.Heartbeat())), clock.get()));
        clock.addAndGet(10_000);
        mirror.expire();
        assertEquals(1, mirror.marks("sky"));
        clock.addAndGet(5001);
        mirror.expire();
        assertEquals(0, mirror.marks("sky"));
        assertTrue(target.calls.contains("unmark sky 42"));
    }

    @Test
    void invalidPropertiesNeverMergeIntoTheLiveFrame() {
        mirror.apply("sky", List.of(mark("twilight:m_known", 42)));
        for (var properties : List.<Map<String, Number>>of(
                Map.of("twilight:unknown", 1), Map.of("twilight:a0", 1f),
                Map.of("twilight:a0", 256), Map.of("twilight:hx", 1))) {
            mirror.apply("sky", List.of(new ModelWire.Frame(uuid, 42, false, false, 0, 0, 0, properties)));
        }
        assertEquals(List.of("mark sky twilight:m_known", "update sky 42 full"), target.calls);
        assertEquals(Map.of("twilight:a0", 1, "twilight:hx", 0.5f), target.lastFrame.values());
    }

    @Test
    void knownModelIsMarkedAndUpdatedAsOneFrame() {
        assertTrue(mirror.apply("Sky", List.of(mark("twilight:m_known", 42))));
        assertEquals(List.of("mark sky twilight:m_known", "update sky 42 full"), target.calls);
        assertEquals(1, mirror.marks("sky"));
    }

    @Test
    void fallbackDecisionsKeepTheModelInDisplayMode() {
        mirror.apply("sky", List.of(mark("twilight:m_new", 1)));
        mirror.apply("sky", List.of(mark("twilight:m_other", 2)));
        assertTrue(target.calls.isEmpty(), "nothing is marked, so the proxy's display bridge keeps drawing the bones");
        assertEquals(0, mirror.marks("sky"));
        assertEquals(Map.of("needs-restart", 1, "unknown-model", 1), mirror.refusals());
        assertEquals(2, refusals.size());
        assertEquals("needs-restart", refusals.get(0).reason());
    }

    @Test
    void aModelThatBecomesRefusedStopsBeingMarked() {
        mirror.apply("sky", List.of(mark("twilight:m_known", 5)));
        target.calls.clear();
        mirror.apply("sky", List.of(mark("twilight:m_other", 5)));
        assertEquals(List.of("unmark sky 5"), target.calls);
        assertEquals(0, mirror.marks("sky"));
    }

    @Test
    void framesAreRebuiltFromDiffsAndBodyOnlyWhenSent() {
        mirror.apply("sky", List.of(mark("twilight:m_known", 9)));
        mirror.apply("sky", List.of(new ModelWire.Frame(uuid, 9, false, false, 0, 0, 0, Map.of("twilight:a0", 77))));
        assertEquals(77, target.lastFrame.values().get("twilight:a0").intValue());
        assertEquals(0.5f, target.lastFrame.values().get("twilight:hx").floatValue(), 0.0001f, "unchanged values survive");
        assertEquals(1.8f, target.lastFrame.height());
        mirror.apply("sky", List.of(new ModelWire.Frame(uuid, 9, false, true, 2f, 1f, 3f, Map.of())));
        assertEquals(3f, target.lastFrame.height());
        assertEquals(77, target.lastFrame.values().get("twilight:a0").intValue());
    }

    @Test
    void framesForUnknownEntitiesAreIgnored() {
        mirror.apply("sky", List.of(new ModelWire.Frame(UUID.randomUUID(), 1, true, false, 0, 0, 0, Map.of("twilight:a0", 1)),
                new ModelWire.Bones(UUID.randomUUID(), Set.of(1)), new ModelWire.Reveal(UUID.randomUUID())));
        assertTrue(target.calls.isEmpty());
    }

    @Test
    void twoBackendsNeverShareState() {
        UUID other = UUID.randomUUID();
        mirror.apply("sky", List.of(mark("twilight:m_known", 1)));
        mirror.apply("surv", List.of(new ModelWire.Mark(other, 1, "twilight:m_known", "bettermodel", "x", new ModelFrame(Map.of(), 1f, 1f, 1f))));
        assertEquals(1, mirror.marks("sky"));
        assertEquals(1, mirror.marks("surv"));
        mirror.clear("sky");
        assertEquals(0, mirror.marks("sky"));
        assertEquals(1, mirror.marks("surv"), "a switch away from one backend leaves the other's state");
        assertTrue(target.calls.contains("clear sky"));
        assertFalse(target.calls.contains("clear surv"));
    }

    @Test
    void marksPerServerAreBounded() {
        List<ModelWire.Op> ops = new ArrayList<>();
        for (int i = 0; i < ModelMirror.MAX_MARKS_PER_SERVER + 10; i++) {
            ops.add(new ModelWire.Mark(UUID.randomUUID(), i, "twilight:m_known", "p", "k", new ModelFrame(Map.of(), 1f, 1f, 1f)));
            if (ops.size() == 100) {
                mirror.apply("sky", ops);
                ops = new ArrayList<>();
                clock.addAndGet(1000);
            }
        }
        if (!ops.isEmpty()) mirror.apply("sky", ops);
        assertEquals(ModelMirror.MAX_MARKS_PER_SERVER, mirror.marks("sky"));
        assertTrue(mirror.refusals().get("over-budget") >= 10);
    }

    @Test
    void operationRateIsLimitedPerServer() {
        List<ModelWire.Op> ops = new ArrayList<>();
        for (int i = 0; i < 100; i++) ops.add(new ModelWire.Reveal(uuid));
        int accepted = 0;
        for (int i = 0; i < ModelMirror.OPS_PER_SECOND / 100 + 5; i++) if (mirror.apply("sky", ops)) accepted++;
        assertEquals(ModelMirror.OPS_PER_SECOND / 100, accepted);
        assertTrue(mirror.dropped() > 0);
        clock.addAndGet(1001);
        assertTrue(mirror.apply("sky", ops), "the window opens again");
        assertTrue(mirror.apply("surv", ops), "another backend has its own budget");
    }

    @Test
    void epochTransitionsCannotReplenishABackendBudget() {
        var ops = java.util.Collections.<ModelWire.Op>nCopies(100, new ModelWire.Heartbeat());
        for (int epoch = 1; epoch <= ModelMirror.OPS_PER_SECOND / ops.size(); epoch++) {
            assertTrue(mirror.apply("sky", new ModelWire.State(epoch, 1, ops), clock.get()));
        }
        var next = new ModelWire.State(100, 1, List.of(mark("twilight:m_known", 4)));
        assertFalse(mirror.apply("sky", next, clock.get()));
        assertEquals(0, mirror.marks("sky"));
        clock.addAndGet(1000);
        assertTrue(mirror.apply("sky", next, clock.get()), "rejection left the epoch and revision available");
    }

    @Test
    void wireByteBudgetIsScopedAndSurvivesModelCleanup() {
        assertTrue(mirror.admitBytes("Sky", ModelMirror.BYTES_PER_SECOND));
        mirror.clear("sky");
        assertFalse(mirror.admitBytes("sky", 1));
        assertTrue(mirror.admitBytes("other", 1));
        clock.addAndGet(1000);
        assertTrue(mirror.admitBytes("sky", 1));
    }

    @Test
    void totalBoneLinksStayWithinTheServerBudget() {
        int capacity = ModelMirror.MAX_BONE_LINKS_PER_SERVER / ModelWire.MAX_BONES;
        Set<Integer> ids = java.util.stream.IntStream.range(0, ModelWire.MAX_BONES).boxed()
                .collect(java.util.stream.Collectors.toSet());
        List<ModelWire.Op> operations = new ArrayList<>();
        for (int i = 0; i <= capacity; i++) {
            UUID model = new UUID(0, i);
            operations.add(new ModelWire.Mark(model, i, "twilight:m_known", "p", "k", new ModelFrame(Map.of(), 1f, 1f, 1f)));
            operations.add(new ModelWire.Bones(model, ids));
        }
        assertTrue(mirror.apply("sky", operations));
        assertEquals(capacity, target.calls.stream().filter(call -> call.startsWith("bones ")).count());
        mirror.apply("sky", List.of(new ModelWire.Forget(new UUID(0, 0)), new ModelWire.Bones(new UUID(0, capacity), ids)));
        assertEquals(capacity + 1, target.calls.stream().filter(call -> call.startsWith("bones ")).count());
    }

    @Test
    void unmarkForgetAndResetClean() {
        mirror.apply("sky", List.of(mark("twilight:m_known", 3)));
        mirror.apply("sky", List.of(new ModelWire.Unmark(uuid, 3)));
        assertEquals(0, mirror.marks("sky"));
        mirror.apply("sky", List.of(mark("twilight:m_known", 3), new ModelWire.Forget(uuid)));
        assertEquals(0, mirror.marks("sky"));
        mirror.apply("sky", List.of(mark("twilight:m_known", 3), new ModelWire.Reset()));
        assertEquals(0, mirror.marks("sky"));
        assertEquals(0, mirror.totalMarks());
    }

    @Test
    void clearingAStreamRestoresOnlyThatBackendsDisplays() {
        mirror.apply("sky", List.of(mark("twilight:m_known", 12)));
        mirror.apply("surv", List.of(mark("twilight:m_known", 12)));
        target.calls.clear();
        mirror.clear("sky");
        assertEquals(List.of("unmark sky 12", "clear sky"), target.calls);
        assertEquals(1, mirror.marks("surv"));
    }

    @Test
    void onlyTheRateLimitCountsAsADroppedStateMessage() {
        var create = new ModelWire.State(100, 1, List.of(mark("twilight:m_known", 42)));
        assertEquals(ModelMirror.Outcome.APPLIED, mirror.applyState("sky", create, 1000));
        // A replay, an older revision and a delta without a baseline are normal and say nothing.
        assertEquals(ModelMirror.Outcome.IGNORED, mirror.applyState("sky", create, 1000));
        var strayFrame = new ModelWire.Frame(UUID.randomUUID(), 7, false, false, 0, 0, 0, Map.of("twilight:a0", 2));
        assertEquals(ModelMirror.Outcome.IGNORED, mirror.applyState("sky", new ModelWire.State(100, 2, List.of(strayFrame)), 1000));
        assertEquals(0, mirror.dropped());
        var flood = new ArrayList<ModelWire.Op>();
        for (int i = 0; i < ModelMirror.OPS_PER_SECOND + 1; i++) flood.add(new ModelWire.Heartbeat());
        assertEquals(ModelMirror.Outcome.RATE_LIMITED, mirror.applyState("sky", new ModelWire.State(100, 3, flood), 1000));
        assertTrue(mirror.dropped() > 0);
    }
}
