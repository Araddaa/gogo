package com.gogo.repository;

import com.gogo.config.Database;
import com.gogo.service.TrafficStats;
import java.sql.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/** 트래픽 시간별·일별 합계 저장과 조회 (TRAFFIC_HOURLY, TRAFFIC_DAILY). */
public final class TrafficRepository implements TrafficStats.Sink {
    public record Hour(LocalDateTime hour, long requests, long pageViews, long apiCalls, long bots, long errors4xx, long errors5xx, long totalMs, int visitors) {}
    public record Day(LocalDate day, long pageViews, long requests, int visitors) {}
    /** Hourly rows older than this are removed when new numbers are saved. */
    static final int KEEP_DAYS = 400;
    private final TravelNoteRepository.Connections connections;

    public TrafficRepository() { this(() -> { Database.initialize(); return Database.open(); }); }
    public TrafficRepository(TravelNoteRepository.Connections connections) { this.connections = connections; }

    /** Adds the hourly deltas; visitor counts keep the larger value (a restart starts counting distinct visitors again). */
    @Override public void save(TrafficStats.Pending pending) throws SQLException {
        try (var c = connections.open()) {
            c.setAutoCommit(false);
            try {
                try (var s = c.prepareStatement("INSERT INTO TRAFFIC_HOURLY(HOUR_START,REQUESTS,PAGE_VIEWS,API_CALLS,BOT_REQUESTS,ERRORS_4XX,ERRORS_5XX,TOTAL_MS,VISITORS) VALUES(?,?,?,?,?,?,?,?,?) "
                        + "ON DUPLICATE KEY UPDATE REQUESTS=REQUESTS+VALUES(REQUESTS),PAGE_VIEWS=PAGE_VIEWS+VALUES(PAGE_VIEWS),API_CALLS=API_CALLS+VALUES(API_CALLS),"
                        + "BOT_REQUESTS=BOT_REQUESTS+VALUES(BOT_REQUESTS),ERRORS_4XX=ERRORS_4XX+VALUES(ERRORS_4XX),ERRORS_5XX=ERRORS_5XX+VALUES(ERRORS_5XX),"
                        + "TOTAL_MS=TOTAL_MS+VALUES(TOTAL_MS),VISITORS=GREATEST(VISITORS,VALUES(VISITORS))")) {
                    for (var h : pending.hours()) {
                        var d = h.delta();
                        s.setObject(1, h.hour()); s.setLong(2, d.requests()); s.setLong(3, d.pages()); s.setLong(4, d.api()); s.setLong(5, d.bots());
                        s.setLong(6, d.errors4xx()); s.setLong(7, d.errors5xx()); s.setLong(8, d.totalMs()); s.setInt(9, h.visitors());
                        s.addBatch();
                    }
                    if (!pending.hours().isEmpty()) s.executeBatch();
                }
                try (var s = c.prepareStatement("INSERT INTO TRAFFIC_DAILY(VISIT_DATE,VISITORS) VALUES(?,?) ON DUPLICATE KEY UPDATE VISITORS=GREATEST(VISITORS,VALUES(VISITORS))")) {
                    for (var d : pending.days()) { s.setObject(1, d.day()); s.setInt(2, d.visitors()); s.addBatch(); }
                    if (!pending.days().isEmpty()) s.executeBatch();
                }
                try (var s = c.prepareStatement("DELETE FROM TRAFFIC_HOURLY WHERE HOUR_START<?")) {
                    s.setObject(1, LocalDate.now().minusDays(KEEP_DAYS).atStartOfDay());
                    s.executeUpdate();
                }
                c.commit();
            } catch (SQLException | RuntimeException e) { c.rollback(); throw e; }
        }
    }

    /** Every hour from {@code from} (inclusive) to {@code to} (exclusive), oldest first; hours without traffic are zero. */
    public List<Hour> hours(LocalDateTime from, LocalDateTime to) throws SQLException {
        var found = new HashMap<LocalDateTime, Hour>();
        try (var c = connections.open(); var s = c.prepareStatement("SELECT HOUR_START,REQUESTS,PAGE_VIEWS,API_CALLS,BOT_REQUESTS,ERRORS_4XX,ERRORS_5XX,TOTAL_MS,VISITORS "
                + "FROM TRAFFIC_HOURLY WHERE HOUR_START>=? AND HOUR_START<?")) {
            s.setObject(1, from); s.setObject(2, to);
            try (var r = s.executeQuery()) {
                while (r.next()) {
                    var at = r.getObject(1, LocalDateTime.class);
                    found.put(at, new Hour(at, r.getLong(2), r.getLong(3), r.getLong(4), r.getLong(5), r.getLong(6), r.getLong(7), r.getLong(8), r.getInt(9)));
                }
            }
        }
        var out = new ArrayList<Hour>();
        for (var h = from; h.isBefore(to); h = h.plusHours(1)) out.add(found.getOrDefault(h, new Hour(h, 0, 0, 0, 0, 0, 0, 0, 0)));
        return out;
    }

    /** Every day from {@code from} to {@code to} (both inclusive), oldest first. */
    public List<Day> days(LocalDate from, LocalDate to) throws SQLException {
        var views = new HashMap<LocalDate, long[]>();
        var visitors = new HashMap<LocalDate, Integer>();
        try (var c = connections.open()) {
            try (var s = c.prepareStatement("SELECT CAST(HOUR_START AS DATE),SUM(PAGE_VIEWS),SUM(REQUESTS) FROM TRAFFIC_HOURLY WHERE HOUR_START>=? AND HOUR_START<? GROUP BY CAST(HOUR_START AS DATE)")) {
                s.setObject(1, from.atStartOfDay()); s.setObject(2, to.plusDays(1).atStartOfDay());
                try (var r = s.executeQuery()) { while (r.next()) views.put(r.getObject(1, LocalDate.class), new long[]{r.getLong(2), r.getLong(3)}); }
            }
            try (var s = c.prepareStatement("SELECT VISIT_DATE,VISITORS FROM TRAFFIC_DAILY WHERE VISIT_DATE>=? AND VISIT_DATE<=?")) {
                s.setObject(1, from); s.setObject(2, to);
                try (var r = s.executeQuery()) { while (r.next()) visitors.put(r.getObject(1, LocalDate.class), r.getInt(2)); }
            }
        }
        var out = new ArrayList<Day>();
        for (var d = from; !d.isAfter(to); d = d.plusDays(1)) {
            long[] v = views.getOrDefault(d, new long[2]);
            out.add(new Day(d, v[0], v[1], visitors.getOrDefault(d, 0)));
        }
        return out;
    }
}
