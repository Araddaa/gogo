package com.gogo.repository;

import com.gogo.service.TrafficStats;
import com.gogo.service.TravelNoteService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;
import java.time.*;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Isolated H2 database using the real CREATE TABLE statements from init.sql. */
class TrafficRepositoryTest {
    private final String url = "jdbc:h2:mem:traffic_" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1";
    private TrafficRepository repo;

    private Connection open() throws SQLException { return DriverManager.getConnection(url, "sa", ""); }

    @BeforeEach void setUp() throws Exception {
        String sql = Files.readString(Path.of("src/main/resources/db/init.sql"));
        var table = Pattern.compile("CREATE TABLE IF NOT EXISTS TRAFFIC_(HOURLY|DAILY) \\(.*?\\) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;", Pattern.DOTALL).matcher(sql);
        int created = 0;
        try (var c = open(); var s = c.createStatement()) {
            while (table.find()) { s.execute(table.group().replace(" ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci", "")); created++; }
        }
        assertEquals(2, created);
        repo = new TrafficRepository(this::open);
    }

    private static TrafficStats.Pending pending(TrafficStats stats) throws SQLException {
        var out = new TrafficStats.Pending[1];
        stats.flush(p -> out[0] = p);
        return out[0];
    }

    @Test void savesAddUpAndVisitorsKeepTheLargerCount() throws SQLException {
        var clock = Clock.fixed(Instant.parse("2026-10-11T05:10:00Z"), TravelNoteService.ZONE);
        var first = new TrafficStats(clock);
        first.record("/", "GET", 200, 40, "1.1.1.1", "Mozilla/5.0");
        first.record("/", "GET", 200, 60, "2.2.2.2", "Mozilla/5.0");
        first.record("/api/x", "GET", 500, 10, "2.2.2.2", "Mozilla/5.0");
        repo.save(pending(first));
        // The server restarted: a new counter sees one more page view from one visitor.
        var second = new TrafficStats(clock);
        second.record("/tarot", "GET", 200, 20, "1.1.1.1", "Mozilla/5.0");
        repo.save(pending(second));

        var hours = repo.hours(LocalDateTime.parse("2026-10-11T13:00"), LocalDateTime.parse("2026-10-11T16:00"));
        assertEquals(3, hours.size(), "hours without traffic are filled with zero");
        var h = hours.get(1);
        assertEquals(LocalDateTime.parse("2026-10-11T14:00"), h.hour());
        assertEquals(4, h.requests());
        assertEquals(3, h.pageViews());
        assertEquals(1, h.apiCalls());
        assertEquals(1, h.errors5xx());
        assertEquals(130, h.totalMs());
        assertEquals(2, h.visitors(), "GREATEST keeps the count from before the restart");
        assertEquals(0, hours.get(2).requests());

        var days = repo.days(LocalDate.parse("2026-10-10"), LocalDate.parse("2026-10-11"));
        assertEquals(2, days.size());
        assertEquals(0, days.get(0).pageViews());
        assertEquals(3, days.get(1).pageViews());
        assertEquals(2, days.get(1).visitors());
    }
}
