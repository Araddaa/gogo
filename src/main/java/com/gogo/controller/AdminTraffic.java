package com.gogo.controller;

import com.gogo.repository.TrafficRepository;
import com.gogo.service.TrafficStats;
import com.gogo.service.TravelNoteService;
import jakarta.servlet.http.HttpServletRequest;
import java.sql.SQLException;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;

/** 관리자 콘솔 트래픽 화면과 대시보드 방문자 카드에 넣을 값을 만든다. */
final class AdminTraffic {
    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("H시");
    private static final DateTimeFormatter HOUR_FULL = DateTimeFormatter.ofPattern("M/d H시");
    private static final DateTimeFormatter MINUTE = DateTimeFormatter.ofPattern("H:mm");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("M/d");
    private static final DateTimeFormatter DAY_FULL = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter STARTED = DateTimeFormatter.ofPattern("MM-dd HH:mm");

    private AdminTraffic() {}

    /** Today's visitors and page views for the dashboard; the in-memory count covers a database that is down. */
    static Map<String, Object> today(TrafficRepository repo, TrafficStats stats, Clock clock) {
        var out = new LinkedHashMap<String, Object>();
        LocalDate today = LocalDate.now(clock);
        int visitors = stats.visitorsToday();
        long pageViews = -1;
        try {
            stats.flush(repo);
            var day = repo.days(today, today).get(0);
            visitors = Math.max(visitors, day.visitors());
            pageViews = day.pageViews();
        } catch (SQLException | RuntimeException e) { out.put("saveFailed", true); }
        out.put("visitors", visitors);
        out.put("pageViews", pageViews);
        out.put("perMinute", perMinute(stats.recent(5)));
        return out;
    }

    static void load(HttpServletRequest req, TrafficRepository repo, TrafficStats stats, Clock clock) {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate today = now.toLocalDate();
        LocalDateTime hour = now.truncatedTo(ChronoUnit.HOURS);
        List<TrafficRepository.Hour> hours = List.of();
        List<TrafficRepository.Day> days = List.of();
        try {
            stats.flush(repo);
            hours = repo.hours(hour.minusHours(23), hour.plusHours(1));
            days = repo.days(today.minusDays(13), today);
        } catch (SQLException | RuntimeException e) {
            req.setAttribute("trafficDbError", true);
        }

        var hourPoints = new ArrayList<AdminChart.Point>();
        for (int i = 0; i < hours.size(); i++) {
            var h = hours.get(i);
            boolean current = h.hour().equals(hour);
            hourPoints.add(new AdminChart.Point(i % 3 == 0 || current ? (current ? "지금" : HOUR.format(h.hour())) : "",
                    HOUR_FULL.format(h.hour()) + (current ? " (지금)" : "") + " · 페이지뷰 " + h.pageViews() + " · 방문자 " + h.visitors() + " · 요청 " + h.requests(),
                    h.pageViews(), current, i % 6 != 0 && !current));
        }
        var dayPoints = new ArrayList<AdminChart.Point>();
        for (int i = 0; i < days.size(); i++) {
            var d = days.get(i);
            boolean isToday = d.day().equals(today);
            dayPoints.add(new AdminChart.Point(isToday ? "오늘" : DAY.format(d.day()),
                    DAY_FULL.format(d.day()) + (isToday ? " (오늘)" : "") + " · 방문자 " + d.visitors() + " · 페이지뷰 " + d.pageViews(),
                    d.visitors(), isToday, i % 2 == 1 && !isToday));
        }
        var minutes = stats.minutes(60);
        var minutePoints = new ArrayList<AdminChart.Point>();
        for (int i = 0; i < minutes.size(); i++) {
            var m = minutes.get(i);
            boolean last = i == minutes.size() - 1;
            minutePoints.add(new AdminChart.Point(m.start().getMinute() % 10 == 0 ? MINUTE.format(m.start()) : "",
                    MINUTE.format(m.start()) + (last ? " (지금)" : "") + " · 요청 " + m.counter().requests() + " · 페이지뷰 " + m.counter().pages(),
                    m.counter().requests(), last, m.start().getMinute() % 20 != 0));
        }
        req.setAttribute("hourChart", AdminChart.of(hourPoints));
        req.setAttribute("dayChart", AdminChart.of(dayPoints));
        req.setAttribute("minuteChart", AdminChart.of(minutePoints));
        req.setAttribute("trafficDays", days);
        req.setAttribute("trafficHours", hours);

        // Today's totals: the database holds everything saved, including what was counted before a restart.
        long requests = 0, pages = 0, api = 0, bots = 0, e4 = 0, e5 = 0;
        for (var h : hours) {
            if (!h.hour().toLocalDate().equals(today)) continue;
            requests += h.requests(); pages += h.pageViews(); api += h.apiCalls(); bots += h.bots(); e4 += h.errors4xx(); e5 += h.errors5xx();
        }
        var todayRow = days.isEmpty() ? null : days.get(days.size() - 1);
        var lastHour = stats.recent(60);
        var t = new LinkedHashMap<String, Object>();
        t.put("visitors", Math.max(stats.visitorsToday(), todayRow == null ? 0 : todayRow.visitors()));
        t.put("pageViews", pages);
        t.put("requests", requests);
        t.put("api", api);
        t.put("bots", bots);
        t.put("other", Math.max(0, requests - pages - api - bots));
        t.put("errors4xx", e4);
        t.put("errors5xx", e5);
        t.put("perMinute", perMinute(stats.recent(5)));
        t.put("hourRequests", lastHour.requests());
        t.put("avgMs", lastHour.averageMs());
        long p95 = lastHour.p95Ms();
        t.put("p95", lastHour.requests() == 0 ? "—" : p95 < 0 ? "2.5초+" : p95 >= 1000 ? (p95 % 1000 == 0 ? p95 / 1000 + "초" : p95 / 1000.0 + "초") : p95 + "ms");
        t.put("hourErrors5xx", lastHour.errors5xx());
        t.put("errorRate", lastHour.requests() == 0 ? "0%" : String.format("%.1f%%", lastHour.errors5xx() * 100.0 / lastHour.requests()));
        t.put("startedAt", STARTED.format(LocalDateTime.ofInstant(stats.startedAt(), clock.getZone())));
        req.setAttribute("t", t);
        req.setAttribute("topPaths", stats.topPaths(15));
    }

    /** Requests per minute over the window, one decimal. */
    static String perMinute(TrafficStats.Counter last5) {
        return String.format("%.1f", last5.requests() / 5.0);
    }

    static Clock clock() { return Clock.system(TravelNoteService.ZONE); }
}
