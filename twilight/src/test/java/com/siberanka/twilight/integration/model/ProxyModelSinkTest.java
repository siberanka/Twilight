package com.siberanka.twilight.integration.model;

import com.siberanka.twilight.protocol.PackChannel;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class ProxyModelSinkTest {
    final AtomicLong clock = new AtomicLong(1_000_000);
    final List<List<ModelWire.Op>> sent = new ArrayList<>();
    boolean carrier = true;
    final ProxyModelSink sink = new ProxyModelSink(EntityModelCatalog.EMPTY, body -> {
        if (!carrier) return false;
        sent.add(decode(body));
        return true;
    }, clock::get);
    final UUID viewer = UUID.randomUUID();
    long viewerStatement = clock.get(), readyStatement = clock.get();

    ModelFrame frame(int a) {
        return new ModelFrame(Map.of("twilight:a0", a, "twilight:hx", 0.25f), 1f, 0.5f, 1f);
    }

    void proxyReady() {
        viewers(List.of(viewer));
        ready(true, List.of("twilight:m_known"));
    }

    void viewers(List<UUID> players) {
        sink.viewers(new PackChannel.Viewers(++viewerStatement, players));
    }

    void ready(boolean reset, List<String> ids) {
        if (reset) readyStatement++;
        sink.ready(new PackChannel.ModelReady(readyStatement, reset, ids));
    }

    @Test
    void sendsTheBaseOnlyAfterTheProxyAdvertisesSupport() {
        proxyReady();
        UUID model = UUID.randomUUID();
        var base = new ModelWire.Target(11, UUID.randomUUID());
        sink.mark(model, "twilight:m_known", "modelengine", "bear", frame(1), base);
        sink.update(7, model, frame(1), true);
        sink.flush();
        assertTrue(sent.stream().flatMap(List::stream).anyMatch(op -> op instanceof ModelWire.Mark mark
                && mark.uuid().equals(model) && mark.target() == null));

        sent.clear();
        ready(true, List.of("twilight:m_known", ModelWire.INTERACTION));
        sink.flush();
        assertTrue(sent.stream().flatMap(List::stream).anyMatch(op -> op instanceof ModelWire.Mark mark
                && mark.uuid().equals(model) && base.equals(mark.target())));
    }

    @Test
    void sendsPivotIdentitiesOnlyToPeersAdvertisingTheNewRevision() {
        proxyReady();
        ready(true, List.of("twilight:m_known", ModelWire.INTERACTION));
        UUID model = UUID.randomUUID();
        var base = new ModelWire.Target(11, UUID.randomUUID());
        var pivots = List.of(new ModelWire.Target(8, UUID.randomUUID()), new ModelWire.Target(9, UUID.randomUUID()));
        sink.mark(model, "twilight:m_known", "modelengine", "bear", frame(1), base, pivots);
        sink.update(7, model, frame(1), true);
        sink.flush();
        assertTrue(sent.stream().flatMap(List::stream).anyMatch(op -> op instanceof ModelWire.Mark mark
                && mark.uuid().equals(model) && base.equals(mark.target()) && mark.pivots().isEmpty()));

        sent.clear();
        ready(true, List.of("twilight:m_known", ModelWire.INTERACTION, ModelWire.PIVOT_LINKS));
        sink.flush();
        assertTrue(sent.stream().flatMap(List::stream).anyMatch(op -> op instanceof ModelWire.Mark mark
                && mark.uuid().equals(model) && base.equals(mark.target()) && pivots.equals(mark.pivots())));
    }

    @Test
    void sendsDisplayModeBoneLinksForAProviderDummyToACapableProxy() {
        proxyReady();
        UUID hitbox = UUID.randomUUID();
        var frame = new ModelFrame(Map.of(), 1, 1, 1);
        var bones = Set.of(8, 9);
        sink.mark(hitbox, ModelWire.INTERACTION, "modelengine", "bear", frame, null);
        sink.bones(hitbox, bones);
        sink.update(10, hitbox, frame, true);
        sink.flush();
        assertFalse(sent.stream().flatMap(List::stream).anyMatch(op -> hitbox.equals(op.uuid())));

        sent.clear();
        ready(true, List.of(ModelWire.INTERACTION));
        sink.flush();
        assertTrue(sent.stream().flatMap(List::stream).anyMatch(op -> op instanceof ModelWire.Mark mark
                && mark.uuid().equals(hitbox) && mark.modelId().equals(ModelWire.INTERACTION) && mark.target() == null));
        assertTrue(sent.stream().flatMap(List::stream).anyMatch(op -> op.equals(new ModelWire.Bones(hitbox, bones))));
    }

    @Test
    void staleViewerStatementsDoNotOverwriteCurrentViewersOrRenewTheLease() {
        var current = new PackChannel.Viewers(viewerStatement + 1, List.of(viewer));
        sink.viewers(current);
        clock.addAndGet(ProxyModelSink.VIEWERS_TTL_MILLIS / 2);
        sink.viewers(new PackChannel.Viewers(viewerStatement, List.of()));
        sink.viewers(current);
        assertEquals(Set.of(viewer), sink.viewers());
        clock.addAndGet(ProxyModelSink.VIEWERS_TTL_MILLIS / 2 + 1);
        assertTrue(sink.viewers().isEmpty());
    }

    @Test
    void readyContinuationsBelongToTheirResetAndDoNotRenewItsLease() {
        ready(true, List.of("twilight:m_previous"));
        ready(true, List.of("twilight:m_known"));
        sink.ready(new PackChannel.ModelReady(readyStatement - 1, false, List.of("twilight:m_previous")));
        sink.ready(new PackChannel.ModelReady(readyStatement - 1, true, List.of("twilight:m_previous")));
        assertFalse(sink.has("twilight:m_previous"));
        clock.addAndGet(ProxyModelSink.READY_TTL_MILLIS / 2);
        ready(false, List.of("twilight:m_second"));
        assertTrue(sink.has("twilight:m_known"));
        assertTrue(sink.has("twilight:m_second"));
        clock.addAndGet(ProxyModelSink.READY_TTL_MILLIS / 2 + 1);
        assertFalse(sink.has("twilight:m_second"));
    }

    @Test
    void reconnectingViewerGetsANewBaseline() {
        proxyReady();
        UUID model = UUID.randomUUID();
        sink.mark(model, "twilight:m_known", "p", "k", frame(1));
        sink.update(3, model, frame(2), true);
        assertTrue(sink.beforeTrack(viewer, model, -1, (uuid, body) -> true));
        sink.forgetViewer(viewer);
        assertFalse(sink.beforeTrack(viewer, model, -1, (uuid, body) -> false));
    }

    @Test
    void accumulatedRemovalsResynchronizeWithABoundedReset() {
        carrier = false;
        for (int i = 0; i <= ProxyModelSink.MAX_MARKS; i++) {
            clock.addAndGet(1000);
            proxyReady();
            UUID model = new UUID(0, i);
            sink.mark(model, "twilight:m_known", "p", "k", frame(1));
            sink.update(3, model, frame(2), true);
            assertTrue(sink.beforeTrack(viewer, model, -1, (uuid, body) -> true));
            sink.forget(model);
        }
        carrier = true;
        sink.flush();
        assertEquals(List.of(List.of(new ModelWire.Reset())), sent);
    }

    long ops() {
        return sent.stream().mapToLong(List::size).sum();
    }

    private static List<ModelWire.Op> decode(byte[] body) {
        return ModelWire.decodeState(body).ops();
    }

    @Test
    void nothingIsSentWithoutABedrockViewerOrWithoutADefinition() {
        UUID e = UUID.randomUUID();
        assertFalse(sink.has("twilight:m_known"), "the proxy has said nothing: display mode");
        sink.mark(e, "twilight:m_known", "modelengine", "bear", frame(1));
        sink.update(5, e, frame(1), true);
        sink.flush();
        assertTrue(sent.isEmpty());
        ready(true, List.of("twilight:m_known"));
        sink.flush();
        assertTrue(sent.isEmpty(), "ready ids alone are not a viewer");
        viewers(List.of(viewer));
        sink.flush();
        assertEquals(1, sent.size());
        assertInstanceOf(ModelWire.Mark.class, sent.get(0).get(0));
    }

    @Test
    void modelsTheProxyCannotShowAreNeverSent() {
        proxyReady();
        UUID e = UUID.randomUUID();
        assertFalse(sink.has("twilight:m_other"));
        sink.mark(e, "twilight:m_other", "modelengine", "bear", frame(1));
        sink.update(5, e, frame(1), true);
        sink.flush();
        assertEquals(0, ops());
    }

    @Test
    void framesAreDiffedAndCoalesced() {
        proxyReady();
        UUID e = UUID.randomUUID();
        sink.mark(e, "twilight:m_known", "modelengine", "bear", frame(1));
        sink.update(5, e, frame(1), true);
        sink.bones(e, Set.of(8, 9));
        sink.flush();
        assertEquals(2, ops(), "mark and bones");
        sent.clear();
        sink.flush();
        assertEquals(0, ops(), "nothing changed, nothing sent");
        sink.update(5, e, frame(2), false);
        sink.update(5, e, frame(3), false);
        sink.update(5, e, frame(4), false);
        sink.flush();
        assertEquals(1, ops(), "three updates in one flush are one frame");
        var f = (ModelWire.Frame) sent.get(0).get(0);
        assertEquals(Map.of("twilight:a0", 4), f.values(), "only the value that changed");
        assertFalse(f.full());
        sent.clear();
        sink.update(5, e, frame(4), true);
        sink.flush();
        var full = (ModelWire.Frame) sent.get(0).get(0);
        assertTrue(full.full());
        assertEquals(2, full.values().size(), "the periodic resend carries everything");
    }

    @Test
    void unmarkAndForgetReachTheProxyOnlyIfItKnewTheMark() {
        proxyReady();
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        sink.mark(a, "twilight:m_known", "p", "k", frame(1));
        sink.update(1, a, frame(1), true);
        sink.mark(b, "twilight:m_known", "p", "k", frame(1));
        sink.update(2, b, frame(1), true);
        sink.flush();
        sent.clear();
        sink.unmark(a, 1);
        sink.forget(b);
        UUID never = UUID.randomUUID();
        sink.mark(never, "twilight:m_known", "p", "k", frame(1));
        sink.unmark(never, 3);
        sink.flush();
        assertEquals(2, ops());
        assertTrue(sent.get(0).stream().anyMatch(op -> op instanceof ModelWire.Unmark u && u.javaId() == 1));
        assertTrue(sent.get(0).stream().anyMatch(op -> op instanceof ModelWire.Forget));
    }

    @Test
    void stateIsReplayedWhenAViewerArrivesAfterNone() {
        proxyReady();
        UUID e = UUID.randomUUID();
        sink.mark(e, "twilight:m_known", "p", "k", frame(1));
        sink.update(5, e, frame(1), true);
        sink.flush();
        sent.clear();
        viewers(List.of());
        sink.flush();
        sink.update(5, e, frame(9), false);
        sink.flush();
        assertTrue(sent.isEmpty(), "nobody watches: nothing is sent");
        viewers(List.of(viewer));
        sink.flush();
        assertInstanceOf(ModelWire.Mark.class, sent.get(0).get(0), "the new viewer's proxy state starts from a full mark");
        assertEquals(9, ((ModelWire.Mark) sent.get(0).get(0)).frame().values().get("twilight:a0").intValue());
    }

    @Test
    void deletionSurvivesViewerGapAndTransportFailureAndShutdownSendsReset() {
        proxyReady();
        UUID id = UUID.randomUUID();
        sink.mark(id, "twilight:m_known", "p", "k", frame(1));
        sink.update(5, id, frame(1), true);
        sink.flush();
        viewers(List.of());
        sink.unmark(id, 5);
        sink.flush();
        sent.clear();
        viewers(List.of(viewer));
        carrier = false;
        sink.flush();
        assertTrue(sent.isEmpty());
        carrier = true;
        sink.flush();
        assertEquals(List.of(new ModelWire.Unmark(id, 5)), sent.getFirst());
        sink.close();
        assertEquals(List.of(new ModelWire.Reset()), sent.getLast());
    }

    @Test
    void recursiveSplitsRespectBothCapsAndLeaveTheRestPending() {
        proxyReady();
        var bones = java.util.stream.IntStream.range(0, ModelWire.MAX_BONES).boxed().collect(java.util.stream.Collectors.toSet());
        int count = 70;
        for (int id = 0; id < count; id++) {
            UUID uuid = UUID.randomUUID();
            sink.mark(uuid, "twilight:m_known", "p", "k", frame(1));
            sink.update(id, uuid, frame(1), true);
            sink.bones(uuid, bones);
        }
        long marks = 0;
        for (int tick = 0; tick < 10 && marks < count; tick++) {
            sent.clear();
            clock.addAndGet(1000);
            sink.flush();
            assertTrue(sent.size() <= ProxyModelSink.MAX_MESSAGES_PER_FLUSH);
            assertTrue(sent.stream().allMatch(batch -> batch.size() <= ProxyModelSink.MAX_OPS_PER_MESSAGE));
            marks += sent.stream().flatMap(List::stream).filter(ModelWire.Mark.class::isInstance).count();
        }
        assertEquals(count, marks);
    }

    @Test
    void staleStatementsFromTheProxyStopTheStream() {
        proxyReady();
        UUID e = UUID.randomUUID();
        sink.mark(e, "twilight:m_known", "p", "k", frame(1));
        sink.update(5, e, frame(1), true);
        clock.addAndGet(ProxyModelSink.VIEWERS_TTL_MILLIS + 1);
        sink.flush();
        assertTrue(sent.isEmpty());
        assertTrue(sink.viewers().isEmpty());
        assertTrue(sink.has("twilight:m_known"), "the ready list lives longer than the viewer list");
        clock.addAndGet(ProxyModelSink.READY_TTL_MILLIS);
        assertFalse(sink.has("twilight:m_known"));
    }

    @Test
    void burstOfModelsStaysWithinTheBudget() {
        proxyReady();
        List<UUID> all = new ArrayList<>();
        for (int i = 0; i < 400; i++) {
            UUID e = UUID.randomUUID();
            all.add(e);
            sink.mark(e, "twilight:m_known", "p", "k", frame(1));
            sink.update(i, e, frame(1), true);
            sink.bones(e, Set.of(1000 + i, 2000 + i, 3000 + i));
        }
        sink.flush();
        assertTrue(sent.size() <= ProxyModelSink.MAX_MESSAGES_PER_FLUSH, "at most " + ProxyModelSink.MAX_MESSAGES_PER_FLUSH + " messages per flush, was " + sent.size());
        for (var message : sent) assertTrue(message.size() <= ModelWire.MAX_OPS);
        int sentFirst = sent.size();
        // The rest follows on later flushes and everything arrives eventually.
        for (int i = 0; i < 60; i++) {
            clock.addAndGet(100);
            sink.flush();
        }
        long marks = sent.stream().flatMap(List::stream).filter(op -> op instanceof ModelWire.Mark).count();
        assertEquals(400, marks);
        assertTrue(sentFirst >= 1);
    }

    @Test
    void noCarrierMeansNothingIsLost() {
        proxyReady();
        UUID e = UUID.randomUUID();
        sink.mark(e, "twilight:m_known", "p", "k", frame(1));
        sink.update(5, e, frame(1), true);
        carrier = false;
        sink.flush();
        assertTrue(sent.isEmpty());
        carrier = true;
        sink.update(5, e, frame(2), false);
        sink.flush();
        assertFalse(sent.isEmpty(), "the same state is offered again; it does not wait for a restart");
    }

    @Test
    void markingAnEntityWithAnotherModelRetiresTheOldMark() {
        proxyReady();
        ready(false, List.of("twilight:m_second"));
        UUID e = UUID.randomUUID();
        sink.mark(e, "twilight:m_known", "p", "k", frame(1));
        sink.update(5, e, frame(1), true);
        sink.flush();
        sent.clear();
        sink.mark(e, "twilight:m_second", "p", "k2", frame(1));
        sink.update(5, e, frame(1), true);
        sink.flush();
        assertInstanceOf(ModelWire.Unmark.class, sent.get(0).getFirst());
        var mark = assertInstanceOf(ModelWire.Mark.class, sent.get(1).getFirst());
        assertEquals("twilight:m_second", mark.modelId());
    }

    @Test
    void marksAreRepeatedSoARestartedProxyLearnsTheModels() {
        proxyReady();
        UUID e = UUID.randomUUID();
        sink.mark(e, "twilight:m_known", "modelengine", "bear", frame(1));
        sink.update(5, e, frame(1), true);
        sink.bones(e, Set.of(8, 9));
        sink.flush();
        assertEquals(2, ops(), "mark and bones");
        sent.clear();
        clock.addAndGet(ProxyModelSink.REFRESH_MILLIS - 1);
        sink.flush();
        assertEquals(List.of(new ModelWire.Heartbeat()), sent.getFirst());
        sent.clear();
        clock.addAndGet(2);
        sink.flush();
        assertEquals(2, ops(), "mark and bones again");
        assertInstanceOf(ModelWire.Mark.class, sent.get(0).get(0));
        sent.clear();
        sink.flush();
        assertEquals(0, ops(), "and then quiet again");
    }

    @Test
    void trackingSendsBothOperationsOnTheViewersConnection() {
        proxyReady();
        UUID carrier = UUID.randomUUID();
        sink.mark(carrier, "twilight:m_known", "modelengine", "bear", frame(7));
        sink.bones(carrier, Set.of(9, 10));
        sink.update(4, carrier, frame(7), true);
        List<String> writes = new ArrayList<>();
        assertTrue(sink.beforeTrack(viewer, UUID.randomUUID(), 9, (recipient, body) -> {
            assertEquals(viewer, recipient);
            var ops = decode(body);
            assertEquals(List.of(new ModelWire.Mark(carrier, 4, "twilight:m_known", "modelengine", "bear", frame(7)),
                    new ModelWire.Bones(carrier, Set.of(9, 10))), ops);
            writes.add("mark and bones");
            return true;
        }));
        writes.add("display spawn");
        assertEquals(List.of("mark and bones", "display spawn"), writes);
        assertTrue(sink.beforeTrack(viewer, carrier, -1, (recipient, body) -> fail("duplicate tracking send")));
        assertFalse(sink.beforeTrack(UUID.randomUUID(), carrier, -1, (recipient, body) -> fail("unlisted viewer")));
    }

    @Test
    void changingTheJavaIdPublishesANewBaselineForTheSameUuid() {
        proxyReady();
        UUID model = UUID.randomUUID();
        sink.mark(model, "twilight:m_known", "modelengine", "bear", frame(7));
        sink.update(4, model, frame(7), true);
        sink.flush();
        sent.clear();

        sink.update(9, model, frame(7), false);
        sink.flush();

        assertEquals(new ModelWire.Mark(model, 9, "twilight:m_known", "modelengine", "bear", frame(7)),
                sent.getFirst().getFirst());
    }

    @Test
    void unencodableCarrierDoesNotBlockOtherModelsInTheBatch() {
        proxyReady();
        UUID bad = UUID.randomUUID(), good = UUID.randomUUID();
        sink.mark(bad, "twilight:m_known", "modelengine", "a".repeat(ModelWire.MAX_NAME + 1), frame(1));
        sink.update(1, bad, frame(1), true);
        sink.mark(good, "twilight:m_known", "modelengine", "bear", frame(7));
        sink.update(2, good, frame(7), true);

        sink.flush();

        assertEquals(List.of(List.of(new ModelWire.Mark(good, 2, "twilight:m_known", "modelengine", "bear", frame(7)),
                new ModelWire.Bones(good, Set.of()))), sent);
    }

    @Test
    void statusFollowsCurrentNegotiation() {
        assertTrue(sink.report().getFirst().contains("waiting for proxy model capabilities"));
        viewers(List.of(viewer));
        assertTrue(sink.report().getFirst().contains("no current proxy model definitions"));
        proxyReady();
        assertTrue(sink.report().getFirst().contains("ready to send"));
        viewers(List.of());
        assertTrue(sink.report().getFirst().contains("no eligible Bedrock viewers"));
    }

    @Test
    void retriesFallbackAfterTheCarrierRejectsIt() {
        proxyReady();
        UUID model = UUID.randomUUID();
        sink.mark(model, "twilight:m_known", "modelengine", "bear", frame(7));
        sink.update(4, model, frame(7), true);
        sink.flush();
        sent.clear();
        sink.unmark(model, 4);
        carrier = false;
        sink.flush();
        assertTrue(sent.isEmpty());
        carrier = true;
        sink.flush();
        assertEquals(List.of(List.of(new ModelWire.Unmark(model, 4))), sent);
    }
}
