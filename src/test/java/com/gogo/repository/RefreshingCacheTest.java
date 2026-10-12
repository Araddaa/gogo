package com.gogo.repository;

import java.sql.SQLException;
import java.util.ArrayDeque;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RefreshingCacheTest {
    private final AtomicLong now = new AtomicLong(1_000_000);
    private final ArrayDeque<Runnable> background = new ArrayDeque<>();
    private final AtomicInteger loads = new AtomicInteger();
    private volatile boolean failing;

    private RefreshingCache<String> cache() {
        return new RefreshingCache<>("test-cache", () -> {
            if (failing) throw new SQLException("down");
            return "v" + loads.incrementAndGet();
        }, 1000, now::get, background::add);
    }

    private void runBackground() { while (!background.isEmpty()) background.poll().run(); }

    @Test void firstRequestLoadsOnceAndLaterRequestsReuseIt() throws SQLException {
        var cache = cache();
        assertEquals("v1", cache.get());
        now.addAndGet(999);
        assertEquals("v1", cache.get());
        assertEquals(1, loads.get());
        assertTrue(background.isEmpty());
    }

    @Test void expiredValueIsServedWhileOneBackgroundReloadRuns() throws SQLException {
        var cache = cache();
        cache.get();
        now.addAndGet(1000);
        assertEquals("v1", cache.get(), "no request waits for the reload");
        assertEquals("v1", cache.get());
        assertEquals(1, background.size(), "only one reload is started");
        runBackground();
        assertEquals("v2", cache.get());
        assertTrue(background.isEmpty(), "fresh again, nothing scheduled");
    }

    @Test void failedReloadKeepsTheOldValueAndRetriesAfterAMinute() throws SQLException {
        var cache = cache();
        cache.get();
        now.addAndGet(1000);
        failing = true;
        cache.get();
        runBackground();
        assertEquals("v1", cache.get());
        assertTrue(background.isEmpty(), "no retry right away");
        now.addAndGet(RefreshingCache.RETRY_MILLIS);
        failing = false;
        cache.get();
        runBackground();
        assertEquals("v2", cache.get());
    }

    @Test void invalidateMakesTheNextRequestReadAgain() throws SQLException {
        var cache = cache();
        cache.get();
        cache.invalidate();
        assertEquals("v2", cache.get());
    }

    @Test void warmUpLoadsInTheBackground() throws SQLException {
        var cache = cache();
        cache.warm();
        assertEquals(0, loads.get());
        runBackground();
        assertEquals(1, loads.get());
        assertEquals("v1", cache.get());
        assertEquals(1, loads.get());
    }

    @Test void failedFirstLoadReachesTheCaller() {
        failing = true;
        assertThrows(SQLException.class, () -> cache().get());
    }
}
