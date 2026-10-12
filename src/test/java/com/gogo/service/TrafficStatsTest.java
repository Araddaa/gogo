package com.gogo.service;

import java.sql.SQLException;
import java.time.*;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TrafficStatsTest {
    private static final String BROWSER = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/140.0 Safari/537.36";

    /** A clock the test moves forward. */
    private static final class TestClock extends Clock {
        Instant now;
        TestClock(String start) { now = Instant.parse(start); }
        void advance(Duration d) { now = now.plus(d); }
        @Override public ZoneId getZone() { return TravelNoteService.ZONE; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    @Test void pagesApiBotsAndErrorsAreCountedSeparately() {
        var clock = new TestClock("2026-10-11T05:10:00Z"); // 14:10 in Seoul
        var stats = new TrafficStats(clock);
        stats.record("/", "GET", 200, 40, "1.1.1.1", BROWSER);
        stats.record("/tarot", "GET", 200, 120, "1.1.1.1", BROWSER);
        stats.record("/api/catalog", "GET", 200, 30, "1.1.1.1", BROWSER);
        stats.record("/tarot/flip", "POST", 303, 20, "1.1.1.1", BROWSER);
        stats.record("/route", "GET", 500, 3000, "2.2.2.2", BROWSER);
        stats.record("/", "GET", 200, 10, "3.3.3.3", "Googlebot/2.1");
        stats.record("/", "GET", 200, 10, "4.4.4.4", null);

        var all = stats.sinceStart();
        assertEquals(7, all.requests());
        assertEquals(2, all.pages(), "the 500 is not a page view and bots never are");
        assertEquals(1, all.api());
        assertEquals(2, all.bots());
        assertEquals(1, all.errors5xx());
        assertEquals(2, stats.visitorsToday(), "bots are not visitors; same browser and address counts once");
        assertEquals(-1, all.p95Ms(), "the slowest request is beyond the last bucket");
    }

    @Test void pathsFoldIdsAndRankByRequests() {
        assertEquals("/api/places/:id", TrafficStats.normalize("/api/places/123"));
        assertEquals("/travel-notes/view", TrafficStats.normalize("/travel-notes/view"));
        assertEquals("/shared-trip/:id", TrafficStats.normalize("/shared-trip/0f3c2a9e-1b2c-4d5e-9f00-112233445566"));
        assertEquals("/", TrafficStats.normalize("/"));
        assertEquals("/", TrafficStats.normalize(""));

        var stats = new TrafficStats(new TestClock("2026-10-11T05:10:00Z"));
        for (int i = 0; i < 3; i++) stats.record("/api/places/" + i, "GET", 200, 10, "1.1.1.1", BROWSER);
        stats.record("/", "GET", 200, 10, "1.1.1.1", BROWSER);
        stats.record("/", "GET", 200, 10, "1.1.1.1", "curl/8.0");
        stats.record("/tarot/flip", "POST", 303, 10, "1.1.1.1", BROWSER);
        var top = stats.topPaths(10);
        assertEquals(2, top.size(), "bots and form posts are not listed");
        assertEquals("/api/places/:id", top.get(0).path());
        assertEquals(3, top.get(0).requests());
    }

    @Test void flushSendsHourlyDeltasOnceAndKeepsThemWhenSavingFails() throws SQLException {
        var clock = new TestClock("2026-10-11T05:59:00Z"); // 14:59 Seoul
        var stats = new TrafficStats(clock);
        stats.record("/", "GET", 200, 10, "1.1.1.1", BROWSER);
        clock.advance(Duration.ofMinutes(2)); // 15:01
        stats.record("/", "GET", 200, 10, "1.1.1.1", BROWSER);
        stats.record("/", "GET", 200, 10, "2.2.2.2", BROWSER);

        assertThrows(SQLException.class, () -> stats.flush(p -> { throw new SQLException("down"); }));
        var saved = new ArrayList<TrafficStats.Pending>();
        stats.flush(saved::add);
        var hours = saved.get(0).hours();
        assertEquals(2, hours.size(), "nothing was lost by the failed save");
        assertEquals(LocalDateTime.parse("2026-10-11T14:00"), hours.get(0).hour());
        assertEquals(1, hours.get(0).delta().pages());
        assertEquals(2, hours.get(1).delta().pages());
        assertEquals(2, hours.get(1).visitors());
        assertEquals(List.of(new TrafficStats.DayVisitors(LocalDate.parse("2026-10-11"), 2)), saved.get(0).days());

        saved.clear();
        stats.flush(saved::add);
        assertTrue(saved.get(0).hours().isEmpty(), "deltas are sent once");
    }

    @Test void theEndedDayIsSavedAfterMidnight() throws SQLException {
        var clock = new TestClock("2026-10-11T14:58:00Z"); // 23:58 Seoul
        var stats = new TrafficStats(clock);
        stats.record("/", "GET", 200, 10, "1.1.1.1", BROWSER);
        stats.record("/", "GET", 200, 10, "2.2.2.2", BROWSER);
        clock.advance(Duration.ofMinutes(3)); // 00:01 next day
        stats.record("/", "GET", 200, 10, "1.1.1.1", BROWSER);
        var saved = new ArrayList<TrafficStats.Pending>();
        stats.flush(saved::add);
        assertEquals(List.of(new TrafficStats.DayVisitors(LocalDate.parse("2026-10-11"), 2), new TrafficStats.DayVisitors(LocalDate.parse("2026-10-12"), 1)),
                saved.get(0).days());
        assertEquals(1, stats.visitorsToday());
    }

    @Test void minutesWindowDropsOldMinutes() {
        var clock = new TestClock("2026-10-11T05:00:30Z");
        var stats = new TrafficStats(clock);
        stats.record("/", "GET", 200, 10, "1.1.1.1", BROWSER);
        clock.advance(Duration.ofMinutes(1));
        stats.record("/", "GET", 200, 10, "1.1.1.1", BROWSER);
        stats.record("/", "GET", 200, 10, "1.1.1.1", BROWSER);
        var minutes = stats.minutes(60);
        assertEquals(60, minutes.size());
        assertEquals(2, minutes.get(59).counter().requests());
        assertEquals(1, minutes.get(58).counter().requests());
        assertEquals(3, stats.recent(5).requests());
        clock.advance(Duration.ofMinutes(60)); // the current minute now reuses the slot of the minute with 2 requests
        assertEquals(0, stats.recent(60).requests(), "an hour later the ring holds nothing current");
        stats.record("/", "GET", 200, 10, "1.1.1.1", BROWSER);
        assertEquals(1, stats.recent(60).requests(), "a reused slot starts from zero");
    }

    @Test void percentileUsesHistogramBuckets() {
        var stats = new TrafficStats(new TestClock("2026-10-11T05:00:00Z"));
        for (int i = 0; i < 19; i++) stats.record("/", "GET", 200, 30, "1.1.1.1", BROWSER);
        stats.record("/", "GET", 200, 700, "1.1.1.1", BROWSER);
        assertEquals(50, stats.sinceStart().p95Ms());
        assertEquals(64, stats.sinceStart().averageMs());
    }
}
