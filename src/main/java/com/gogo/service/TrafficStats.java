package com.gogo.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.SQLException;
import java.time.*;
import java.util.*;
import java.util.regex.Pattern;

/**
 * 서버가 받은 요청을 메모리에서 집계한다 (관리자 콘솔의 트래픽 화면).
 * - 분 단위(최근 60분)와 페이지별 통계는 메모리에만 있고 서버를 다시 켜면 비워진다.
 * - 시간·일 단위 합계는 {@link #flush}로 DB에 더해 쌓는다(TRAFFIC_HOURLY, TRAFFIC_DAILY).
 * 개인정보: IP·User-Agent는 저장하지 않는다. 방문자는 하루마다 새로 만드는 무작위 값과 섞은 해시로만 구분하고, 그 수만 센다.
 */
public final class TrafficStats {
    /** Response-time histogram upper bounds in ms; the last bucket is "slower than 2.5 s". */
    static final long[] BOUNDS = {50, 100, 250, 500, 1000, 2500};
    private static final Pattern BOT = Pattern.compile("(?i)bot|crawl|spider|slurp|curl|wget|python|java/|okhttp|headless|monitor|uptime|httpclient|go-http|axios|node-fetch|scrapy|facebookexternalhit|preview");
    private static final Pattern ID_SEGMENT = Pattern.compile("[0-9]+|[0-9a-fA-F-]{16,}");
    private static final int MAX_PATHS = 300;
    private static final String OTHER_PATHS = "(기타)";
    // Declared after the constants above: building it needs BOUNDS.
    public static final TrafficStats INSTANCE = new TrafficStats(Clock.system(TravelNoteService.ZONE));

    public enum Kind { PAGE, API, OTHER }

    /** Counts for one minute, hour or path. */
    public static final class Counter {
        long requests, pages, api, bots, s4xx, s5xx, totalMs;
        final long[] histogram = new long[BOUNDS.length + 1];

        void add(Kind kind, boolean bot, int status, long ms) {
            requests++;
            if (bot) bots++;
            else if (kind == Kind.PAGE) pages++;
            if (kind == Kind.API) api++;
            if (status >= 500) s5xx++; else if (status >= 400) s4xx++;
            totalMs += ms;
            int i = 0;
            while (i < BOUNDS.length && ms > BOUNDS[i]) i++;
            histogram[i]++;
        }
        void merge(Counter o) {
            requests += o.requests; pages += o.pages; api += o.api; bots += o.bots; s4xx += o.s4xx; s5xx += o.s5xx; totalMs += o.totalMs;
            for (int i = 0; i < histogram.length; i++) histogram[i] += o.histogram[i];
        }
        public long requests() { return requests; }
        public long pages() { return pages; }
        public long api() { return api; }
        public long bots() { return bots; }
        public long errors4xx() { return s4xx; }
        public long errors5xx() { return s5xx; }
        public long totalMs() { return totalMs; }
        public long averageMs() { return requests == 0 ? 0 : Math.round((double) totalMs / requests); }
        /** Upper bound of the bucket holding the 95th percentile; -1 when slower than the last bound. */
        public long p95Ms() {
            if (requests == 0) return 0;
            long target = (long) Math.ceil(requests * 0.95), seen = 0;
            for (int i = 0; i < histogram.length; i++) { seen += histogram[i]; if (seen >= target) return i < BOUNDS.length ? BOUNDS[i] : -1; }
            return -1;
        }
    }

    public record Minute(LocalDateTime start, Counter counter) {}
    public record PathRow(String path, long requests, long averageMs, long errors) {}
    /** Unsaved additions for one hour, plus that hour's distinct visitors so far. */
    public record HourDelta(LocalDateTime hour, Counter delta, int visitors) {}
    public record DayVisitors(LocalDate day, int visitors) {}
    public record Pending(List<HourDelta> hours, List<DayVisitors> days) {}
    public interface Sink { void save(Pending pending) throws SQLException; }

    private final Clock clock;
    private final Instant startedAt;
    private final Counter[] minutes = new Counter[60];
    private final long[] minuteKeys = new long[60];
    private final Map<Long, Counter> unflushed = new HashMap<>();
    private final Map<Long, Set<Long>> hourVisitors = new HashMap<>();
    private final Map<String, Counter> paths = new HashMap<>();
    private final Counter sinceStart = new Counter();
    private final SecureRandom random = new SecureRandom();
    private LocalDate day;
    private byte[] salt;
    private Set<Long> dayVisitors = new HashSet<>();
    /** The day that just ended, kept until its final visitor count is saved. */
    private DayVisitors endedDay;

    public TrafficStats(Clock clock) {
        this.clock = clock;
        this.startedAt = clock.instant();
        Arrays.fill(minuteKeys, -1);
    }

    public static boolean isBot(String userAgent) { return userAgent == null || userAgent.isBlank() || BOT.matcher(userAgent).find(); }

    /** Path inside the app with ids folded, e.g. /api/places/123 -> /api/places/:id. */
    static String normalize(String path) {
        if (path == null || path.isEmpty()) return "/";
        var out = new StringBuilder();
        for (String part : path.split("/", -1)) {
            if (out.length() > 0 || !part.isEmpty()) out.append('/');
            out.append(ID_SEGMENT.matcher(part).matches() ? ":id" : part);
        }
        String text = out.length() == 0 ? "/" : out.toString().replace("//", "/");
        return text.length() > 80 ? text.substring(0, 80) + "…" : text;
    }

    static Kind kind(String path, String method, int status) {
        if (path.startsWith("/api/")) return Kind.API;
        return "GET".equals(method) && status >= 200 && status < 300 ? Kind.PAGE : Kind.OTHER;
    }

    public void record(String path, String method, int status, long ms, String remoteAddr, String userAgent) {
        Instant now = clock.instant();
        LocalDateTime local = LocalDateTime.ofInstant(now, clock.getZone());
        boolean bot = isBot(userAgent);
        Kind kind = kind(path, method, status);
        long minute = now.getEpochSecond() / 60, hour = hourKey(local);
        synchronized (this) {
            int slot = (int) (minute % 60);
            if (minuteKeys[slot] != minute) { minuteKeys[slot] = minute; minutes[slot] = new Counter(); }
            minutes[slot].add(kind, bot, status, ms);
            unflushed.computeIfAbsent(hour, k -> new Counter()).add(kind, bot, status, ms);
            sinceStart.add(kind, bot, status, ms);
            if (kind != Kind.OTHER && !bot) {
                String key = normalize(path);
                if (!paths.containsKey(key) && paths.size() >= MAX_PATHS) key = OTHER_PATHS;
                paths.computeIfAbsent(key, k -> new Counter()).add(kind, false, status, ms);
            }
            if (!bot) {
                rollDay(local.toLocalDate());
                long visitor = visitor(remoteAddr, userAgent);
                dayVisitors.add(visitor);
                hourVisitors.computeIfAbsent(hour, k -> new HashSet<>()).add(visitor);
                // Only the current and previous hour can still be flushed; older sets are no longer needed.
                hourVisitors.keySet().removeIf(h -> h < hour - 1);
            }
        }
    }

    private void rollDay(LocalDate today) {
        if (today.equals(day)) return;
        if (day != null) endedDay = new DayVisitors(day, dayVisitors.size());
        day = today;
        salt = new byte[16];
        random.nextBytes(salt);
        dayVisitors = new HashSet<>();
    }

    private long visitor(String remoteAddr, String userAgent) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            digest.update(salt);
            digest.update(String.valueOf(remoteAddr).getBytes(StandardCharsets.UTF_8));
            digest.update((byte) 0);
            digest.update(String.valueOf(userAgent).getBytes(StandardCharsets.UTF_8));
            byte[] h = digest.digest();
            long v = 0;
            for (int i = 0; i < 8; i++) v = (v << 8) | (h[i] & 0xff);
            return v;
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    private long hourKey(LocalDateTime local) { return local.toLocalDate().toEpochDay() * 24 + local.getHour(); }
    private static LocalDateTime hourStart(long key) { return LocalDate.ofEpochDay(Math.floorDiv(key, 24)).atStartOfDay().plusHours(Math.floorMod(key, 24)); }

    /** Adds everything recorded since the last flush to the database; on failure it is kept for the next try. */
    public void flush(Sink sink) throws SQLException {
        Pending pending;
        synchronized (this) {
            var hours = new ArrayList<HourDelta>();
            for (var e : new TreeMap<>(unflushed).entrySet())
                hours.add(new HourDelta(hourStart(e.getKey()), e.getValue(), hourVisitors.getOrDefault(e.getKey(), Set.of()).size()));
            unflushed.clear();
            var days = new ArrayList<DayVisitors>();
            if (endedDay != null) days.add(endedDay);
            if (day != null) days.add(new DayVisitors(day, dayVisitors.size()));
            endedDay = null;
            pending = new Pending(hours, days);
        }
        if (pending.hours().isEmpty() && pending.days().isEmpty()) return;
        try { sink.save(pending); }
        catch (SQLException | RuntimeException e) {
            synchronized (this) {
                for (var h : pending.hours()) unflushed.computeIfAbsent(hourKey(h.hour()), k -> new Counter()).merge(h.delta());
                if (endedDay == null) for (var d : pending.days()) if (!d.day().equals(day)) endedDay = d;
            }
            throw e;
        }
    }

    /** The last {@code count} minutes, oldest first; minutes without requests are empty counters. */
    public synchronized List<Minute> minutes(int count) {
        Instant now = clock.instant();
        long current = now.getEpochSecond() / 60;
        var out = new ArrayList<Minute>();
        for (long m = current - count + 1; m <= current; m++) {
            int slot = (int) Math.floorMod(m, 60L);
            Counter c = minuteKeys[slot] == m ? copy(minutes[slot]) : new Counter();
            out.add(new Minute(LocalDateTime.ofInstant(Instant.ofEpochSecond(m * 60), clock.getZone()), c));
        }
        return out;
    }

    /** Sum of the last {@code count} minutes. */
    public Counter recent(int count) {
        var total = new Counter();
        for (Minute m : minutes(count)) total.merge(m.counter());
        return total;
    }

    public synchronized Counter sinceStart() { return copy(sinceStart); }
    public Instant startedAt() { return startedAt; }
    public synchronized int visitorsToday() { return day != null && day.equals(LocalDate.now(clock)) ? dayVisitors.size() : 0; }

    /** Most requested pages and API paths since the server started. */
    public synchronized List<PathRow> topPaths(int limit) {
        return paths.entrySet().stream()
                .sorted(Comparator.comparingLong((Map.Entry<String, Counter> e) -> e.getValue().requests).reversed().thenComparing(Map.Entry::getKey))
                .limit(limit)
                .map(e -> new PathRow(e.getKey(), e.getValue().requests, e.getValue().averageMs(), e.getValue().s4xx + e.getValue().s5xx))
                .toList();
    }

    private static Counter copy(Counter c) { var out = new Counter(); out.merge(c); return out; }
}
