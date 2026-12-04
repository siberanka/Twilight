package com.siberanka.twilight.integration.display;

import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DisplayRechecksTest {
    @Test void pendingRequestsShareOneReconciliationAndDisconnectCancelsIt() {
        var rechecks = new DisplayRechecks<String>();
        var tasks = new ArrayDeque<Runnable>();
        var reconciled = new AtomicInteger();
        for (int i = 0; i < 100_000; i++) rechecks.submit("viewer", tasks::add, reconciled::incrementAndGet);
        assertEquals(1, tasks.size());
        tasks.remove().run();
        assertEquals(1, reconciled.get());
        rechecks.submit("viewer", tasks::add, reconciled::incrementAndGet);
        rechecks.remove("viewer");
        rechecks.submit("viewer", tasks::add, reconciled::incrementAndGet);
        assertEquals(1, tasks.size());
        tasks.remove().run();
        assertEquals(1, reconciled.get());
    }
}
