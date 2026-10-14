package com.gogo.service;

import com.google.gson.*;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

/**
 * 두 장소 사이의 실제 도로·보행 경로를 오픈소스 길찾기 서버(OSRM, FOSSGIS 운영 routing.openstreetmap.de)에서 받는다.
 * 키가 필요 없고 OpenStreetMap 도로망을 쓴다. 공개 서버라서 적게, 느리지 않게 부르도록:
 *  - 루트 한 장에 필요한 구간을 한꺼번에 병렬로 요청하고 전체 대기 시간을 제한한다.
 *  - 같은 구간은 메모리에 하루 동안 캐시한다.
 *  - 실패하면 빈 값을 돌려주고, 호출하는 쪽은 직선·추정치로 대신한다.
 */
public final class RouteGeometryService {
    public enum Profile {
        ROAD("https://routing.openstreetmap.de/routed-car/route/v1/driving/"),
        FOOT("https://routing.openstreetmap.de/routed-foot/route/v1/foot/");
        final String base;
        Profile(String base) { this.base = base; }
    }
    /** 경로 한 구간. coords는 [위도, 경도] 목록. */
    public record Path(double km, int minutes, double[][] coords) {}
    public record Point(double lat, double lng) {}

    /** 이 거리(직선, km)보다 먼 구간은 걸어서 갈 거리가 아니라 보행 경로를 찾지 않는다. */
    public static final double WALKABLE_KM = 4;
    private static final Duration WAIT = Duration.ofSeconds(5);
    private static final long TTL = Duration.ofHours(24).toMillis();
    private static final int MAX_CACHE = 3000;
    private static final Map<String, Cached> CACHE = new ConcurrentHashMap<>();
    private static final Map<String, CompletableFuture<Path>> IN_FLIGHT = new ConcurrentHashMap<>();
    private record Cached(Path path, long at) {}

    private final HttpClient http;
    private final boolean online;
    private final java.util.function.BiFunction<Profile,Point[],Path> requester;

    public RouteGeometryService() { this(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build(), true); }
    RouteGeometryService(HttpClient http, boolean online) { this.http = http; this.online = online;this.requester=null; }
    RouteGeometryService(java.util.function.BiFunction<Profile,Point[],Path> requester){this.http=null;this.online=true;this.requester=requester;}

    /** 공개 서버가 한꺼번에 많은 요청을 거절하지 않도록, 서버 전체에서 동시에 3개까지만 보낸다. */
    private static final ExecutorService POOL = Executors.newFixedThreadPool(3, runnable -> {
        Thread thread = new Thread(runnable, "route-geometry"); thread.setDaemon(true); return thread;
    });

    /** 한 페이지를 그리려고 기다리는 최대 시간. 늦은 구간은 이번엔 직선으로 그리고, 다 받으면 캐시돼 다음에 쓰인다. */
    private static final long PAGE_WAIT_MILLIS = 6000;
    /** 공개 서버가 멈췄을 때 페이지마다 기다리지 않도록: 연속 3번 실패하면 1분 동안 요청하지 않는다.
     *  길게 쉬면 서버가 금방 살아나도 그동안 지도가 비므로 짧게 둔다. 화면(route-map.js)도 그동안 다시 확인한다. */
    private static final int TRIP_AFTER = 3;
    private static final long PAUSE_MILLIS = Duration.ofMinutes(1).toMillis();
    private static final Map<Profile,java.util.concurrent.atomic.AtomicInteger> FAILURES = new ConcurrentHashMap<>();
    private static final Map<Profile,Long> PAUSED_UNTIL = new ConcurrentHashMap<>();

    /** 길찾기 서버를 잠시 쉬는 중인지 (화면 안내용). */
    public static boolean paused() { return Arrays.stream(Profile.values()).anyMatch(RouteGeometryService::paused); }
    private static boolean paused(Profile profile) { return System.currentTimeMillis() < PAUSED_UNTIL.getOrDefault(profile,0L); }
    private static void failed(Profile profile) { var failures=FAILURES.computeIfAbsent(profile,p->new java.util.concurrent.atomic.AtomicInteger());if (failures.incrementAndGet() >= TRIP_AFTER) { PAUSED_UNTIL.put(profile,System.currentTimeMillis() + PAUSE_MILLIS); failures.set(0); } }
    private static void succeeded(Profile profile) { FAILURES.computeIfAbsent(profile,p->new java.util.concurrent.atomic.AtomicInteger()).set(0); }
    public static boolean pending(Profile profile,Point from,Point to){return IN_FLIGHT.containsKey(key(profile,from,to));}

    public Map<String, Path> fetch(List<Point[]> legs, Profile profile) { return fetch(Map.of(profile, legs)); }

    /** 여러 구간을 받는다(동시 3개, 모든 경로 종류를 한꺼번에). 결과 맵의 키는 key(profile, from, to). 실패·시간 초과 구간은 빠진다. */
    public Map<String, Path> fetch(Map<Profile, List<Point[]>> jobs) {
        Map<String, Path> out = new ConcurrentHashMap<>();
        Map<String,CompletableFuture<Path>> pending = new LinkedHashMap<>();
        // Roads first: optional walking requests must not delay the main itinerary.
        for (Profile profile : Profile.values()) for (Point[] leg : jobs.getOrDefault(profile,List.of())) {
            String key = key(profile, leg[0], leg[1]);
            Cached cached = CACHE.get(key);
            if (cached != null && System.currentTimeMillis() - cached.at < TTL) { if (cached.path != null) out.put(key, cached.path); continue; }
            if (!online || paused(profile)) continue;
            var future=IN_FLIGHT.computeIfAbsent(key,k->CompletableFuture.supplyAsync(()->{
                if(paused(profile))return null;
                Path path=requester==null?request(profile,leg):requester.apply(profile,leg);
                if(path!=null)remember(key,path);return path;
            },POOL));
            pending.put(key,future);
            future.whenComplete((path,error)->IN_FLIGHT.remove(key,future));
        }
        long deadline = System.currentTimeMillis() + PAGE_WAIT_MILLIS;
        for (var entry : pending.entrySet()) {
            try { Path path=entry.getValue().get(Math.max(1, deadline - System.currentTimeMillis()), TimeUnit.MILLISECONDS);if(path!=null)out.put(entry.getKey(),path); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
            catch (ExecutionException | TimeoutException ignored) { /* 받은 구간만 쓴다. 남은 요청은 뒤에서 마저 받아 캐시한다 */ }
        }
        // An earlier queued future may finish while a later one is being awaited.
        for(var entry:pending.entrySet())if(entry.getValue().isDone()&&!entry.getValue().isCompletedExceptionally()){
            Path path=entry.getValue().getNow(null);if(path!=null)out.put(entry.getKey(),path);
        }
        return new HashMap<>(out);
    }

    /** 한 구간 요청. 429(요청 많음)·5xx면 잠깐 쉬었다가 한 번 더 시도한다. 성공·실패 모두 캐시해 같은 요청을 반복하지 않는다. */
    private Path request(Profile profile, Point[] leg) {
        String key = key(profile, leg[0], leg[1]);
        String url = profile.base + coord(leg[0]) + ";" + coord(leg[1]) + "?overview=full&geometries=geojson";
        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(WAIT)
            .header("User-Agent", "gogo-travel-planner/1.0 (student JSP project)").GET().build();
        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() == 200) { succeeded(profile); Path path = parse(response.body()); remember(key, path); return path; }
                if (response.statusCode() != 429 && response.statusCode() < 500) { succeeded(profile); remember(key, null); return null; }
            } catch (java.io.IOException e) { /* 한 번 더 */ }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); return null; }
            if (paused(profile)) return null;
            try { Thread.sleep(700); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return null; }
        }
        failed(profile);
        return null; // 일시적 실패는 캐시하지 않는다 (다음에 다시 시도)
    }

    public static String key(Profile profile, Point a, Point b) { return profile + ":" + coord(a) + ";" + coord(b); }

    /** OSRM 응답에서 거리·시간·경로를 꺼낸다. 화면에 보이지 않는 촘촘한 점은 줄인다 (약 3m). */
    static Path parse(String body) {
        try {
            JsonObject root = JsonParser.parseString(body).getAsJsonObject();
            if (!"Ok".equals(root.get("code").getAsString())) return null;
            JsonObject route = root.getAsJsonArray("routes").get(0).getAsJsonObject();
            JsonArray points = route.getAsJsonObject("geometry").getAsJsonArray("coordinates");
            double[][] coords = new double[points.size()][];
            for (int i = 0; i < points.size(); i++) {
                JsonArray p = points.get(i).getAsJsonArray();
                coords[i] = new double[]{round(p.get(1).getAsDouble()), round(p.get(0).getAsDouble())};
            }
            return new Path(route.get("distance").getAsDouble() / 1000, (int) Math.ceil(route.get("duration").getAsDouble() / 60), simplify(coords, .00003));
        } catch (RuntimeException e) { return null; }
    }

    static double[][] simplify(double[][] pts, double tolerance) {
        if (pts.length < 3) return pts;
        boolean[] keep = new boolean[pts.length]; keep[0] = keep[pts.length - 1] = true;
        Deque<int[]> stack = new ArrayDeque<>(); stack.push(new int[]{0, pts.length - 1});
        while (!stack.isEmpty()) {
            int[] span = stack.pop(); int a = span[0], b = span[1];
            double dy = pts[b][0] - pts[a][0], dx = pts[b][1] - pts[a][1], lengthSquared = dx * dx + dy * dy, max = tolerance; int index = -1;
            for (int i = a + 1; i < b; i++) {
                // 선분 밖으로 나갔다 돌아오는 길도 보존한다 (무한 직선으로 재면 거리가 0이 된다).
                double t = lengthSquared == 0 ? 0 : Math.max(0, Math.min(1,
                    ((pts[i][1] - pts[a][1]) * dx + (pts[i][0] - pts[a][0]) * dy) / lengthSquared));
                double d = Math.hypot(pts[i][1] - (pts[a][1] + t * dx), pts[i][0] - (pts[a][0] + t * dy));
                if (d > max) { max = d; index = i; }
            }
            if (index > 0) { keep[index] = true; stack.push(new int[]{a, index}); stack.push(new int[]{index, b}); }
        }
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i < pts.length; i++) if (keep[i]) out.add(pts[i]);
        return out.toArray(double[][]::new);
    }

    private static void remember(String key, Path path) {
        if (CACHE.size() > MAX_CACHE) CACHE.clear();
        CACHE.put(key, new Cached(path, System.currentTimeMillis()));
    }
    private static String coord(Point p) { return String.format(Locale.ROOT, "%.5f,%.5f", p.lng, p.lat); }
    private static double round(double v) { return Math.round(v * 1e5) / 1e5; }
}
