package com.gogo.service;

import com.gogo.config.ApiException;
import com.gogo.model.*;
import com.google.gson.*;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * 추천 결과(후보 최대 12곳)로 여행 루트를 짠다.
 * 1) 여행 기간 × 하루 방문 수(여행 스타일)만큼, 출발지 주변에 모인 추천지를 고른다 (가까움 + 추천 순위).
 * 2) 출발지에서 가까운 곳부터 잇고(최근접 이웃), 교차하는 구간을 풀어(2-opt) 이동 거리를 줄인다.
 * 3) 순서대로 날짜에 나누고, 구간마다 이동 시간을 매겨 도착·출발 시각을 정한다.
 * 이동 시간은 LegTimer가 정한다. 기본은 직선거리 × 1.3(도로 보정) 추정치이고, RouteServlet은 실제 도로·보행 경로(OSRM) 값을 넘긴다.
 */
public final class RouteService {
    /** 한 구간의 이동. source는 화면 표시용 근거 (도로 실측, 도보 실측, 추정). */
    public record Timing(double km, int minutes, String source) {}
    public interface LegTimer { Timing time(double fromLat, double fromLng, double toLat, double toLng, boolean transit); }
    /** 직선거리 × 1.3 추정. 실제 경로를 받지 못한 구간도 이 값을 쓴다. */
    public static final LegTimer ESTIMATE = (aLat, aLng, bLat, bLng, transit) -> {
        double road = TravelRules.distanceKm(aLat, aLng, bLat, bLng) * RouteService.ROAD_FACTOR;
        return new Timing(road, travelMinutes(road, transit), transit ? "대중교통 추정" : "추정");
    };
    /** 직선거리를 도로 거리로 어림할 때 곱하는 값. */
    public static final double ROAD_FACTOR = 1.3;
    private static final int DAY_START = 10 * 60;
    private static final double RANK_PENALTY_KM = 3;   // 추천 순위가 한 칸 내려갈 때 더하는 거리
    private static final String[] COLORS = {"#ff8164", "#3866ff", "#2f9a70", "#8a6fd1"};
    private final DartBoard board;

    public RouteService(DartBoard board) { this.board = board; }

    record Spot(long placeId, String name, String address, String regionName, String provinceName, List<String> themes, double lat, double lng, int rank) {}

    public TripRoute plan(JsonObject snapshot, Long startPlaceId) { return plan(snapshot, startPlaceId, ESTIMATE); }

    /** 방문 순서는 timer와 상관없이 같다 (직선거리로 정한다). 그래서 먼저 추정치로 짜고, 실제 경로를 받은 뒤 다시 짜도 순서가 바뀌지 않는다. */
    public TripRoute plan(JsonObject snapshot, Long startPlaceId, LegTimer timer) {
        List<Spot> pool = spots(snapshot);
        if (pool.isEmpty()) throw new ApiException(404, "루트를 짤 추천 여행지가 없어요. 게임으로 여행지를 먼저 찾아주세요.");
        JsonObject condition = snapshot.has("tripCondition") && snapshot.get("tripCondition").isJsonObject() ? snapshot.getAsJsonObject("tripCondition") : new JsonObject();
        String period = text(condition, "periodCode", "ONE_NIGHT"), style = text(condition, "travelStyleCode", "BALANCED"), transport = text(condition, "transportCode", "PUBLIC");
        int dayCount = switch (period) { case "DAY_TRIP" -> 1; case "TWO_NIGHTS" -> 3; case "LONG_TRIP" -> 4; default -> 2; };
        int perDay = switch (style) { case "BUSY" -> 4; case "RELAXED" -> 2; default -> 3; };
        int stay = switch (style) { case "BUSY" -> 60; case "RELAXED" -> 120; default -> 90; };
        boolean transit = transport.equals("PUBLIC");

        Spot start = pool.stream().filter(s -> startPlaceId != null && s.placeId == startPlaceId).findFirst().orElse(pool.get(0));
        int need = Math.min(pool.size(), dayCount * perDay);
        List<Spot> chosen = pool.stream()
            .sorted(Comparator.comparingDouble(s -> s == start ? -1 : km(start, s) + s.rank * RANK_PENALTY_KM))
            .limit(need).toList();
        List<Spot> order = improve(nearestNeighbour(chosen, start));

        dayCount = Math.min(dayCount, order.size());
        List<RouteDay> days = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        double totalKm = 0; int totalMove = 0, index = 0, globalOrder = 1;
        Spot previous = null;
        for (int d = 0; d < dayCount; d++) {
            int size = order.size() / dayCount + (d < order.size() % dayCount ? 1 : 0);
            List<RouteStop> stops = new ArrayList<>();
            List<String> legUrls = new ArrayList<>();
            double dayKm = 0; int dayMove = 0, clock = DAY_START;
            for (int i = 0; i < size; i++, index++) {
                Spot spot = order.get(index);
                double legKm = 0; int legMinutes = 0; String legSource = null;
                if (previous != null) {
                    Timing timing = timer.time(previous.lat, previous.lng, spot.lat, spot.lng, transit);
                    legKm = timing.km(); legMinutes = timing.minutes(); legSource = timing.source();
                    if (i > 0) clock += legMinutes; // 둘째 날부터 첫 이동은 아침 출발 시각에 포함한다
                    else clock = DAY_START + legMinutes;
                    dayKm += legKm; dayMove += legMinutes;
                    if (legKm > 80) notes.add(previous.name + " → " + spot.name + " 구간은 약 " + Math.round(legKm) + "km로 이동이 길어요. 출발지를 바꿔보거나 이동 시간을 넉넉히 잡으세요.");
                    if (i > 0) legUrls.add(legUrl(previous, spot, transit));
                }
                double[] xy = board.project(spot.lat, spot.lng);
                String arrive = time(clock);
                clock += stay;
                stops.add(new RouteStop(globalOrder++, spot.placeId, spot.name, spot.address, spot.regionName, spot.themes, spot.lat, spot.lng,
                    xy[0], xy[1], arrive, time(clock), legKm, legMinutes, previous != null && i == 0, legSource));
                previous = spot;
            }
            totalKm += dayKm; totalMove += dayMove;
            String dayUrl = transit || stops.size() < 2 ? null : dayUrl(stops);
            days.add(new RouteDay(d + 1, stops, dayUrl, legUrls, COLORS[d % COLORS.length], dayKm, dayMove));
        }
        if (pool.size() < dayCount * perDay) notes.add("추천 여행지가 " + pool.size() + "곳이라 하루 일정이 여유 있게 짜였어요.");
        if (transit) notes.add("대중교통 시간은 평균 속도로 어림한 값이에요(가까운 구간은 걷는 시간). 배차 간격에 따라 달라질 수 있어요.");
        notes.add("식사·숙박 시간은 일정에 넣지 않았어요.");

        Set<Long> used = new HashSet<>(); for (Spot s : order) used.add(s.placeId);
        List<TripRoute.Candidate> unused = pool.stream().filter(s -> !used.contains(s.placeId)).map(s -> new TripRoute.Candidate(s.placeId, s.name, s.regionName)).toList();
        String area = order.stream().map(Spot::provinceName).filter(s -> !s.isBlank()).findFirst().orElse("국내");
        String periodLabel = switch (period) { case "DAY_TRIP" -> "당일치기"; case "TWO_NIGHTS" -> "2박 3일"; case "LONG_TRIP" -> "3박 4일"; default -> "1박 2일"; };
        String styleLabel = switch (style) { case "BUSY" -> "빼곡하게"; case "RELAXED" -> "느긋하게"; default -> "균형 있게"; };
        String transportLabel = switch (transport) { case "CAR" -> "자차"; case "RENTAL" -> "렌터카"; case "ANY" -> "자동차 기준"; default -> "대중교통"; };
        return new TripRoute(area + " " + periodLabel + " 여행 루트", periodLabel, styleLabel, transportLabel, transit ? "traffic" : "car",
            days, unused, notes, totalKm, totalMove, order.size(), pool.size(), start.placeId);
    }

    /** 지도에서 루트가 보이도록 자른 viewBox [x, y, w, h]. 너무 가까운 곳끼리여도 최소 크기를 둔다. */
    public double[] viewBox(TripRoute route) {
        double x0 = Double.MAX_VALUE, y0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, y1 = -Double.MAX_VALUE;
        for (RouteDay day : route.getDays()) for (RouteStop s : day.getStops()) {
            x0 = Math.min(x0, s.getX()); x1 = Math.max(x1, s.getX()); y0 = Math.min(y0, s.getY()); y1 = Math.max(y1, s.getY());
        }
        double size = Math.max(Math.max(x1 - x0, y1 - y0), 60), pad = size * .28;
        double cx = (x0 + x1) / 2, cy = (y0 + y1) / 2, w = Math.max(x1 - x0, 60) + pad * 2, h = Math.max(y1 - y0, 60) + pad * 2;
        // 너무 길쭉하면 읽기 어려우니 가로:세로를 3:4 ~ 4:3 사이로 맞춘다.
        if (w / h > 4 / 3.0) h = w * 3 / 4; else if (h / w > 4 / 3.0) w = h * 3 / 4;
        return new double[]{round(cx - w / 2), round(cy - h / 2), round(w), round(h)};
    }

    /**
     * 지도에 이름표를 붙일 방문 순서 번호. 방문 순서대로 놓아 보다가 앞선 이름표와 겹치면 번호 핀만 남긴다.
     * unit은 화면 1px에 해당하는 지도 단위이며, 이름표는 핀 위 16px에 12px 글자로 그려진다.
     */
    public Set<Integer> labelled(TripRoute route, double unit) {
        Set<Integer> shown = new HashSet<>();
        List<double[]> boxes = new ArrayList<>();
        // 번호 핀(반지름 11px)도 가리면 안 되는 자리로 먼저 둔다. 자기 핀은 이름표 아래에 있어 겹치지 않는다.
        for (RouteDay day : route.getDays()) for (RouteStop s : day.getStops())
            boxes.add(new double[]{s.getX() - 11 * unit, s.getY() - 11 * unit, s.getX() + 11 * unit, s.getY() + 11 * unit});
        for (RouteDay day : route.getDays()) for (RouteStop s : day.getStops()) {
            double w = (s.getName().length() * 12 + 8) * unit, h = 14 * unit, cy = s.getY() - 20 * unit; // 아래 끝 -13px: 자기 핀(-11px)과 닿지 않는다
            double[] box = {s.getX() - w / 2, cy - h / 2, s.getX() + w / 2, cy + h / 2};
            if (boxes.stream().noneMatch(b -> b[0] < box[2] && box[0] < b[2] && b[1] < box[3] && box[1] < b[3])) { boxes.add(box); shown.add(s.getOrder()); }
        }
        return shown;
    }

    // ------------------------------------------------------------------ ordering

    static List<Spot> nearestNeighbour(List<Spot> spots, Spot start) {
        List<Spot> left = new ArrayList<>(spots), order = new ArrayList<>();
        left.remove(start); order.add(start);
        while (!left.isEmpty()) {
            Spot last = order.get(order.size() - 1);
            Spot next = Collections.min(left, Comparator.comparingDouble(s -> km(last, s)));
            left.remove(next); order.add(next);
        }
        return order;
    }
    /**
     * 출발지를 고정한 열린 경로 다듬기.
     * 2-opt: 두 구간을 바꿔 이었을 때 짧아지면 사이를 뒤집는다.
     * Or-opt: 한 곳을 빼서 다른 자리에 넣었을 때 짧아지면 옮긴다 (가까운 곳을 두고 되돌아오는 동선을 없앤다).
     */
    static List<Spot> improve(List<Spot> path) {
        List<Spot> p = new ArrayList<>(path);
        boolean better = true;
        for (int pass = 0; better && pass < 50; pass++) {
            better = false;
            for (int i = 1; i < p.size() - 1; i++) for (int k = i + 1; k < p.size(); k++) {
                double before = km(p.get(i - 1), p.get(i)) + (k + 1 < p.size() ? km(p.get(k), p.get(k + 1)) : 0);
                double after = km(p.get(i - 1), p.get(k)) + (k + 1 < p.size() ? km(p.get(i), p.get(k + 1)) : 0);
                if (after + 1e-9 < before) { Collections.reverse(p.subList(i, k + 1)); better = true; }
            }
            double current = length(p);
            for (int i = 1; i < p.size(); i++) for (int j = 1; j < p.size(); j++) {
                if (i == j) continue;
                List<Spot> moved = new ArrayList<>(p);
                moved.add(j, moved.remove(i));
                double length = length(moved);
                if (length + 1e-9 < current) { p = moved; current = length; better = true; }
            }
        }
        return p;
    }
    static double length(List<Spot> path) {
        double sum = 0; for (int i = 1; i < path.size(); i++) sum += km(path.get(i - 1), path.get(i)); return sum;
    }

    // ------------------------------------------------------------------ helpers

    static int travelMinutes(double roadKm, boolean transit) {
        double minutes = transit ? roadKm / 25 * 60 + 10 : roadKm / 45 * 60 + 5; // 대중교통 평균 25km/h + 대기, 자동차 45km/h + 주차
        return (int) Math.ceil(minutes / 5) * 5;
    }
    private static double km(Spot a, Spot b) { return TravelRules.distanceKm(a.lat, a.lng, b.lat, b.lng); }
    private static String time(int minutes) { return String.format("%02d:%02d", minutes / 60 % 24, minutes % 60); }
    private static double round(double v) { return Math.round(v * 10) / 10.0; }
    private static String text(JsonObject o, String key, String fallback) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : fallback;
    }
    private static String point(String name, double lat, double lng) {
        String clean = name.replaceAll("[,/]", " ").strip();
        return URLEncoder.encode(clean, StandardCharsets.UTF_8).replace("+", "%20") + String.format(Locale.ROOT, ",%.6f,%.6f", lat, lng);
    }
    private static String legUrl(Spot from, Spot to, boolean transit) {
        return "https://map.kakao.com/link/by/" + (transit ? "traffic" : "car") + "/" + point(from.name, from.lat, from.lng) + "/" + point(to.name, to.lat, to.lng);
    }
    /** 카카오맵 길찾기는 경유지를 5개까지 받는다 (출발+경유 5+도착 = 7곳). 하루 방문은 최대 4곳이라 넉넉하다. */
    private static String dayUrl(List<RouteStop> stops) {
        StringBuilder url = new StringBuilder("https://map.kakao.com/link/by/car");
        for (RouteStop s : stops.subList(0, Math.min(stops.size(), 7))) url.append('/').append(point(s.getName(), s.getLatitude(), s.getLongitude()));
        return url.toString();
    }

    static List<Spot> spots(JsonObject snapshot) {
        List<Spot> out = new ArrayList<>();
        if (!snapshot.has("candidates") || !snapshot.get("candidates").isJsonArray()) return out;
        int rank = 0;
        for (JsonElement element : snapshot.getAsJsonArray("candidates")) {
            if (!element.isJsonObject()) continue;
            JsonObject c = element.getAsJsonObject();
            double lat = number(c, "latitude"), lng = number(c, "longitude");
            if (!NationalAreas.validCoordinates(lat, lng)) continue;
            List<String> themes = new ArrayList<>();
            if (c.has("themes") && c.get("themes").isJsonArray()) for (JsonElement t : c.getAsJsonArray("themes")) themes.add(TravelRules.LABELS.getOrDefault(t.getAsString(), t.getAsString()));
            out.add(new Spot(c.has("placeId") ? c.get("placeId").getAsLong() : rank + 1, text(c, "name", "여행지"), text(c, "address", ""),
                text(c, "regionName", ""), text(c, "provinceName", ""), themes, lat, lng, rank++));
        }
        return out;
    }
    private static double number(JsonObject o, String key) {
        try { return o.get(key).getAsDouble(); } catch (RuntimeException e) { return Double.NaN; }
    }
}
