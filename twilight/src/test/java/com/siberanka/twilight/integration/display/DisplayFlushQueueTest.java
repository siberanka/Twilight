package com.siberanka.twilight.integration.display;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DisplayFlushQueueTest {
    private long tick = 1000;
    private final List<Runnable> scheduled = new ArrayList<>();
    private int idle;

    private DisplayFlushQueue queue(int budget) {
        return new DisplayFlushQueue(budget, (task, millis) -> scheduled.add(task), () -> tick, () -> idle++);
    }

    /** Runs the scheduled drain of the next tick. */
    private void nextTick() {
        tick++;
        List<Runnable> due = new ArrayList<>(scheduled);
        scheduled.clear();
        due.forEach(Runnable::run);
    }

    private static final class Node implements DisplayFlushQueue.Target {
        final String name;
        final DisplayFlushQueue.Slot slot = new DisplayFlushQueue.Slot(this);
        final List<Integer> lags = new ArrayList<>();
        final List<String> order;
        boolean alive = true, sends = true;
        int revision, sentRevision;

        Node(String name, List<String> order) { this.name = name; this.order = order; }

        @Override public boolean alive() { return alive; }

        @Override public boolean flush(int lag) {
            if (!sends) return false;
            sentRevision = revision;
            lags.add(lag);
            order.add(name);
            return true;
        }
    }

    @Test void tiersFlushNearEveryTickAndFarLess() {
        assertEquals(1, DisplayFlushQueue.interval(10 * 10));
        assertEquals(1, DisplayFlushQueue.interval(16 * 16));
        assertEquals(2, DisplayFlushQueue.interval(30 * 30));
        assertEquals(4, DisplayFlushQueue.interval(50 * 50));
        assertEquals(8, DisplayFlushQueue.interval(200 * 200));
        assertEquals(8, DisplayFlushQueue.interval(Double.MAX_VALUE));
    }

    @Test void aMarkWithinBudgetFlushesAtOnce() {
        DisplayFlushQueue queue = queue(2);
        List<String> order = new ArrayList<>();
        Node a = new Node("a", order), b = new Node("b", order);
        queue.mark(a.slot, 1);
        queue.mark(b.slot, 1);
        assertEquals(List.of("a", "b"), order);
        assertEquals(0, queue.pending());
        assertTrue(scheduled.isEmpty());
    }

    @Test void whatTheBudgetCannotCarryWaitsAndGoesNearestFirst() {
        DisplayFlushQueue queue = queue(1);
        List<String> order = new ArrayList<>();
        Node first = new Node("first", order), far = new Node("far", order), near = new Node("near", order), mid = new Node("mid", order);
        queue.mark(first.slot, 4);
        queue.mark(far.slot, 100 * 100);
        queue.mark(near.slot, 4 * 4);
        queue.mark(mid.slot, 20 * 20);
        assertEquals(List.of("first"), order);
        assertEquals(3, queue.pending());
        assertEquals(1, scheduled.size());
        nextTick();
        assertEquals(List.of("first", "near"), order);
        nextTick();
        assertEquals(List.of("first", "near", "mid"), order);
        nextTick();
        assertEquals(List.of("first", "near", "mid", "far"), order);
        assertEquals(0, queue.pending());
        assertEquals(1, idle);
    }

    @Test void updatesThatArriveWhileWaitingMergeIntoOneFlush() {
        DisplayFlushQueue queue = queue(1);
        List<String> order = new ArrayList<>();
        Node a = new Node("a", order), b = new Node("b", order);
        queue.mark(a.slot, 1);
        for (int i = 0; i < 100_000; i++) {
            b.revision = i;
            queue.mark(b.slot, 1);
        }
        assertEquals(1, queue.pending());
        assertEquals(1, scheduled.size());
        nextTick();
        assertEquals(List.of("a", "b"), order);
        assertEquals(99_999, b.sentRevision);
    }

    @Test void farDisplaysAreFlushedLessOftenAndGetTheGapAsLag() {
        DisplayFlushQueue queue = queue(100);
        List<String> order = new ArrayList<>();
        Node node = new Node("n", order);
        double far = 50 * 50;
        queue.mark(node.slot, far);
        assertEquals(1, node.lags.size());
        for (int i = 0; i < 3; i++) {
            nextTick();
            queue.mark(node.slot, far);
            assertEquals(1, node.lags.size(), "held back at tick " + i);
        }
        nextTick();
        assertEquals(2, node.lags.size());
        assertEquals(4, node.lags.get(1));
    }

    @Test void farDisplayGetsServedUnderContinuousNearbyLoad() {
        DisplayFlushQueue queue = queue(1);
        List<String> order = new ArrayList<>();
        Node near = new Node("near", order), far = new Node("far", order);
        queue.mark(near.slot, 1);
        queue.mark(far.slot, 100 * 100);
        for (int i = 0; i < DisplayFlushQueue.MAX_LAG; i++) {
            queue.mark(near.slot, 1);
            nextTick();
        }
        assertEquals(1, far.lags.size());
    }

    @Test void lagIsCapped() {
        DisplayFlushQueue queue = queue(100);
        List<String> order = new ArrayList<>();
        Node node = new Node("n", order);
        queue.mark(node.slot, 1);
        tick += 500;
        queue.mark(node.slot, 1);
        assertEquals(DisplayFlushQueue.MAX_LAG, node.lags.get(1));
    }

    @Test void deadTargetsAreDropped() {
        DisplayFlushQueue queue = queue(1);
        List<String> order = new ArrayList<>();
        Node busy = new Node("busy", order), gone = new Node("gone", order);
        queue.mark(busy.slot, 1);
        queue.mark(gone.slot, 1);
        assertEquals(1, queue.pending());
        gone.alive = false;
        nextTick();
        assertEquals(0, queue.pending());
        assertEquals(List.of("busy"), order);
    }

    @Test void aFlushThatSendsNothingDoesNotCostBudget() {
        DisplayFlushQueue queue = queue(1);
        List<String> order = new ArrayList<>();
        Node quiet = new Node("quiet", order), busy = new Node("busy", order);
        quiet.sends = false;
        queue.mark(quiet.slot, 1);
        queue.mark(busy.slot, 1);
        assertEquals(List.of("busy"), order);
    }

    @Test void aHundredModelsWorthOfUpdatesStayWithinTheBudgetEveryTick() {
        int budget = 300;
        DisplayFlushQueue queue = queue(budget);
        List<String> order = new ArrayList<>();
        List<Node> nodes = new ArrayList<>();
        for (int i = 0; i < 2500; i++) nodes.add(new Node("n" + i, order));
        for (int t = 0; t < 40; t++) {
            order.clear();
            for (int i = 0; i < nodes.size(); i++) queue.mark(nodes.get(i).slot, (double) (i % 64) * (i % 64));
            assertTrue(order.size() <= budget, "marks of tick " + t + " flushed " + order.size());
            order.clear();
            nextTick();
            assertTrue(order.size() <= budget, "drain of tick " + t + " flushed " + order.size());
        }
        assertTrue(queue.pending() > 0);
        assertTrue(queue.deferred() > 0);
    }
}
