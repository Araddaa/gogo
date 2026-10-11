package com.gogo.service;

import com.gogo.config.Database;
import com.gogo.config.ServerErrorLog;
import com.gogo.config.SessionRegistry;
import com.gogo.realtime.SharedTripEndpoint;
import com.gogo.realtime.VolleyEndpoint;
import com.google.gson.JsonParser;
import java.lang.management.ManagementFactory;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.text.NumberFormat;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/** Everything the local developer page shows. Secrets are reported only as set or empty. */
public final class DevDashboard {
    public record Check(String name, String state, String detail, long millis) {}
    public record Item(String label, String value) {}
    public record ErrorRow(String time, int status, String method, String path, String type) {}
    public record Snapshot(String generatedAt, List<Check> services, List<Item> settings, List<Item> data, List<Item> runtime,
                           List<Item> realtime, List<ErrorRow> errors, long errorTotal) {}

    /** Non-secret settings shown as they are (feature switches, loopback endpoints, timeouts). */
    static final List<String> SHOWN = List.of("GOGO_SLM_ENABLED", "GOGO_SLM_ENDPOINT", "GOGO_SLM_MODEL", "GOGO_SLM_TIMEOUT_MS",
            "GOGO_MASCOT_SLM_ENABLED", "GOGO_MASCOT_SLM_ENDPOINT", "GOGO_MASCOT_RECOMMEND_TIMEOUT_MS", "GOGO_MASCOT_WEB_SEARCH_ENABLED",
            "GOGO_FOOD_INFO_BACKFILL", "GOGO_SECURE_COOKIE", "GOGO_ALLOWED_ORIGINS", "GOGO_DEV_DASHBOARD");
    /** Credentials and connection strings: only whether they are configured. */
    static final List<String> SECRET = List.of("GOGO_DB_URL", "GOGO_DB_USER", "GOGO_DB_PASSWORD", "TOUR_API_KEY");
    private static final Set<String> LOOPBACK = Set.of("127.0.0.1", "localhost", "[::1]", "::1");
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss").withZone(SEOUL);
    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1))
            .followRedirects(HttpClient.Redirect.NEVER).build();

    private DevDashboard() {}

    public static Snapshot snapshot(Map<String, String> config, String serverInfo) {
        var data = CompletableFuture.supplyAsync(DevDashboard::data);
        var services = services(config);
        return new Snapshot(TIME.format(Instant.now()), services, settings(config), data.join(), runtime(serverInfo), realtime(), errors(), ServerErrorLog.total());
    }

    /** DB and the three local AI servers, checked side by side; each has its own short timeout. */
    public static List<Check> services(Map<String, String> config) {
        var db = CompletableFuture.supplyAsync(DevDashboard::database);
        var tarot = CompletableFuture.supplyAsync(() -> service("타로 AI (llama.cpp)", enabled(config, "GOGO_SLM_ENABLED"),
                config.getOrDefault("GOGO_SLM_ENDPOINT", "http://127.0.0.1:8081/v1/chat/completions")));
        var mascot = CompletableFuture.supplyAsync(() -> service("감감이 대화 서버", enabled(config, "GOGO_MASCOT_SLM_ENABLED"),
                config.getOrDefault("GOGO_MASCOT_SLM_ENDPOINT", "http://127.0.0.1:8083/v1/mascot/chat")));
        var recommend = CompletableFuture.supplyAsync(() -> service("감감이 추천 모델 (llama.cpp)", enabled(config, "GOGO_MASCOT_SLM_ENABLED"),
                "http://127.0.0.1:8084/health"));
        return List.of(db.join(), tarot.join(), mascot.join(), recommend.join());
    }

    public static List<ErrorRow> errors() {
        return ServerErrorLog.recent().stream().map(e -> new ErrorRow(TIME.format(e.at()), e.status(), e.method(), e.path(), e.type())).toList();
    }

    public static String now() { return TIME.format(Instant.now()); }

    static boolean enabled(Map<String, String> config, String key) { return Boolean.parseBoolean(config.getOrDefault(key, "false").strip()); }

    public static List<Item> settings(Map<String, String> config) {
        var out = new ArrayList<Item>();
        for (String key : SHOWN) out.add(new Item(key, config.getOrDefault(key, "").isBlank() ? "(기본값)" : config.get(key).strip()));
        for (String key : SECRET) out.add(new Item(key, config.getOrDefault(key, "").isBlank() ? "비어 있음" : "설정됨"));
        return out;
    }

    /** Health URL of a configured loopback endpoint; anything else is refused rather than contacted. */
    static URI healthUri(String endpoint) {
        URI uri = URI.create(endpoint.strip());
        if (!"http".equals(uri.getScheme()) || uri.getHost() == null || !LOOPBACK.contains(uri.getHost()) || uri.getUserInfo() != null)
            throw new IllegalArgumentException("Only local http endpoints are checked");
        return URI.create("http://" + uri.getHost() + (uri.getPort() > 0 ? ":" + uri.getPort() : "") + "/health");
    }

    static Check service(String name, boolean on, String endpoint) {
        if (!on) return new Check(name, "OFF", "설정에서 꺼짐", 0);
        long started = System.nanoTime();
        try {
            URI health = healthUri(endpoint);
            var response = CLIENT.send(HttpRequest.newBuilder(health).timeout(Duration.ofMillis(1500)).GET().build(), HttpResponse.BodyHandlers.ofString());
            long ms = (System.nanoTime() - started) / 1_000_000;
            String where = health.getHost() + ":" + health.getPort();
            if (response.statusCode() != 200) return new Check(name, "DOWN", where + " · HTTP " + response.statusCode(), ms);
            return new Check(name, "OK", where + summary(response.body()), ms);
        } catch (IllegalArgumentException e) {
            return new Check(name, "DOWN", "로컬 주소가 아니라 확인하지 않음", 0);
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            return new Check(name, "DOWN", "응답 없음 (" + e.getClass().getSimpleName() + ")", (System.nanoTime() - started) / 1_000_000);
        }
    }

    /** A few known health fields; the rest of the body is not shown. */
    static String summary(String body) {
        try {
            var json = JsonParser.parseString(body).getAsJsonObject();
            var parts = new ArrayList<String>();
            for (String key : List.of("status", "modelVersion", "chatBackend", "recommendationModelVersion"))
                if (json.has(key) && json.get(key).isJsonPrimitive()) parts.add(json.get(key).getAsString());
            return parts.isEmpty() ? "" : " · " + String.join(" · ", parts);
        } catch (RuntimeException e) { return ""; }
    }

    static Check database() {
        long started = System.nanoTime();
        try (Connection connection = Database.open(); Statement statement = connection.createStatement()) {
            statement.execute("SELECT 1");
            String version = connection.getMetaData().getDatabaseProductName() + " " + connection.getMetaData().getDatabaseProductVersion();
            return new Check("데이터베이스", "OK", version, (System.nanoTime() - started) / 1_000_000);
        } catch (SQLException | RuntimeException e) {
            return new Check("데이터베이스", "DOWN", "연결 실패 (" + e.getClass().getSimpleName() + ")", (System.nanoTime() - started) / 1_000_000);
        }
    }

    private static final Map<String, String> COUNTS = new LinkedHashMap<>();
    static {
        COUNTS.put("활성 장소", "SELECT COUNT(*) FROM TOURISM_PLACE WHERE IS_ACTIVE=1");
        COUNTS.put("지역(시·군·구)", "SELECT COUNT(*) FROM TOURISM_REGION");
        COUNTS.put("활성 사용자", "SELECT COUNT(*) FROM APP_USER WHERE IS_ACTIVE=1");
        COUNTS.put("관리자", "SELECT COUNT(*) FROM APP_USER WHERE IS_ACTIVE=1 AND USER_ROLE='ADMIN'");
        COUNTS.put("후기", "SELECT COUNT(*) FROM PLACE_REVIEW");
        COUNTS.put("후기 사진", "SELECT COUNT(*) FROM PLACE_REVIEW_PHOTO");
        COUNTS.put("여행 팁", "SELECT COUNT(*) FROM PLACE_REVIEW_TIP");
        COUNTS.put("게시글", "SELECT COUNT(*) FROM TRAVEL_NOTE");
        COUNTS.put("공유 여행방", "SELECT COUNT(*) FROM SHARED_TRIP");
        COUNTS.put("보관한 추천", "SELECT COUNT(*) FROM SAVED_RECOMMENDATION");
        COUNTS.put("음식점 정보", "SELECT COUNT(*) FROM TOURISM_PLACE_FOOD_INFO");
        COUNTS.put("음식점 정보 최근 갱신", "SELECT MAX(FETCHED_AT) FROM TOURISM_PLACE_FOOD_INFO");
    }

    static List<Item> data() {
        var out = new ArrayList<Item>();
        try (Connection connection = Database.open(); Statement statement = connection.createStatement()) {
            statement.setQueryTimeout(5);
            var number = NumberFormat.getIntegerInstance(Locale.KOREA);
            for (var count : COUNTS.entrySet()) {
                // One missing table (migration not applied yet) must not hide the other numbers.
                try (ResultSet row = statement.executeQuery(count.getValue())) {
                    Object value = row.next() ? row.getObject(1) : null;
                    out.add(new Item(count.getKey(), display(value, number)));
                } catch (SQLException e) { out.add(new Item(count.getKey(), "— (조회 실패)")); }
            }
        } catch (SQLException | RuntimeException e) {
            out.add(new Item("데이터베이스", "연결할 수 없어 집계하지 못했어요"));
        }
        return out;
    }

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    static String display(Object value, NumberFormat number) {
        if (value == null) return "—";
        if (value instanceof Number n) return number.format(n.longValue());
        if (value instanceof java.sql.Timestamp t) return STAMP.format(t.toLocalDateTime());
        if (value instanceof java.time.LocalDateTime t) return STAMP.format(t);
        return value.toString();
    }

    public static List<Item> runtime(String serverInfo) {
        var memory = Runtime.getRuntime();
        long used = (memory.totalMemory() - memory.freeMemory()) / (1024 * 1024), max = memory.maxMemory() / (1024 * 1024);
        long uptime = ManagementFactory.getRuntimeMXBean().getUptime();
        return List.of(
                new Item("서버", serverInfo),
                new Item("Java", System.getProperty("java.version") + " (" + System.getProperty("java.vendor") + ")"),
                new Item("가동 시간", duration(uptime)),
                new Item("시작 시각", TIME.format(Instant.ofEpochMilli(ManagementFactory.getRuntimeMXBean().getStartTime()))),
                new Item("힙 메모리", used + " MB / " + max + " MB"),
                new Item("CPU 코어", String.valueOf(memory.availableProcessors())),
                new Item("스레드", String.valueOf(ManagementFactory.getThreadMXBean().getThreadCount())));
    }

    static String duration(long millis) {
        long seconds = millis / 1000, days = seconds / 86400, hours = seconds % 86400 / 3600, minutes = seconds % 3600 / 60;
        return (days > 0 ? days + "일 " : "") + (days > 0 || hours > 0 ? hours + "시간 " : "") + minutes + "분";
    }

    public static List<Item> realtime() {
        int[] sessions = SessionRegistry.counts();
        var volley = VolleyEndpoint.stats();
        var shared = SharedTripEndpoint.stats();
        return List.of(
                new Item("세션", sessions[0] + "개 (로그인 " + sessions[1] + ")"),
                new Item("배구 연결", volley.get("connections") + "명 · 로비 " + volley.get("lobby") + "명"),
                new Item("배구 방", volley.get("rooms") + "개 (경기 중 " + volley.get("playing") + ")"),
                new Item("공유 여행 접속", shared.get("rooms") + "개 방 · " + shared.get("connections") + "명"));
    }
}
