package com.gogo.service;

import com.gogo.config.Database;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 여행 루트의 숙소 찾기. 한국관광공사 국문 관광정보(KorService2)의 숙박(contentTypeId 32)을 그때그때 받아온다.
 * 숙박은 추천 여행지가 아니라 DB(TOURISM_PLACE)에 넣지 않는다. 인증키는 장소 적재와 같은 .env의 TOUR_API_KEY.
 * - nearby: 좌표 근처 숙소 (가까운 순). 5km 안에 3곳이 안 되면 20km까지 넓힌다.
 * - search: 이름으로 찾기 (이미 예약한 숙소).
 * 같은 요청은 6시간 동안 메모리에 캐시한다. 가격·빈방 정보는 관광공사 자료에 없어 다루지 않는다.
 */
public final class LodgingService {
    public record Lodging(String contentId, String name, String address, double lat, double lng, String tel, String imageUrl, Integer distanceMeters) {}
    /** 키가 없거나 관광공사 서버가 응답하지 않을 때. 메시지는 화면에 그대로 보여줘도 된다. */
    public static final class Unavailable extends Exception {
        public Unavailable(String message) { super(message); }
    }

    static final String CONTENT_TYPE = "32";
    private static final String BASE = "https://apis.data.go.kr/B551011/KorService2/";
    private static final Duration TIMEOUT = Duration.ofSeconds(6);
    private static final long CACHE_MILLIS = 6 * 60 * 60 * 1000L;
    private static final int MAX_CACHE = 500;
    private record Cached(List<Lodging> items, long at) {}
    private static final Map<String, Cached> CACHE = new ConcurrentHashMap<>();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();

    public List<Lodging> nearby(double lat, double lng) throws Unavailable {
        String key = String.format(Locale.ROOT, "near:%.3f,%.3f", lat, lng);   // 약 100m 안의 요청은 같은 결과를 쓴다
        List<Lodging> hit = cached(key);
        if (hit != null) return hit;
        String point = String.format(Locale.ROOT, "&arrange=E&mapX=%.6f&mapY=%.6f", lng, lat);
        List<Lodging> found = call("locationBasedList2", point + "&radius=5000");
        if (found.size() < 3) found = call("locationBasedList2", point + "&radius=20000");
        return store(key, found);
    }

    public List<Lodging> search(String keyword) throws Unavailable {
        String clean = keyword.strip().replaceAll("\\s+", " ");
        String key = "q:" + clean.toLowerCase(Locale.ROOT);
        List<Lodging> hit = cached(key);
        if (hit != null) return hit;
        return store(key, call("searchKeyword2", "&arrange=A&keyword=" + URLEncoder.encode(clean, StandardCharsets.UTF_8)));
    }

    private static List<Lodging> cached(String key) {
        Cached c = CACHE.get(key);
        return c != null && System.currentTimeMillis() - c.at() < CACHE_MILLIS ? c.items() : null;
    }
    private static List<Lodging> store(String key, List<Lodging> items) {
        if (CACHE.size() > MAX_CACHE) CACHE.clear();   // 단순하게: 너무 많이 쌓이면 비운다
        CACHE.put(key, new Cached(List.copyOf(items), System.currentTimeMillis()));
        return items;
    }

    private List<Lodging> call(String operation, String params) throws Unavailable {
        String key;
        try { key = Database.settings().getOrDefault("TOUR_API_KEY", "").strip(); }
        catch (IOException e) { key = ""; }
        if (key.isEmpty()) throw new Unavailable("숙소 정보를 불러오려면 .env에 TOUR_API_KEY가 필요해요.");
        String encodedKey = key.matches(".*%[0-9A-Fa-f]{2}.*") ? key : URLEncoder.encode(key, StandardCharsets.UTF_8);
        String url = BASE + operation + "?serviceKey=" + encodedKey + "&MobileOS=ETC&MobileApp=gogo&_type=json&numOfRows=20&pageNo=1&contentTypeId=" + CONTENT_TYPE + params;
        try {
            HttpResponse<String> response = HTTP.send(HttpRequest.newBuilder(URI.create(url)).timeout(TIMEOUT).GET().build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) throw new Unavailable("관광공사 숙소 정보를 지금 불러올 수 없어요. 잠시 후 다시 시도해주세요.");
            return parse(response.body());
        } catch (IOException e) {
            throw new Unavailable("관광공사 숙소 정보에 연결하지 못했어요. 인터넷 연결을 확인하고 다시 시도해주세요.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new Unavailable("숙소 정보를 불러오다 멈췄어요. 다시 시도해주세요.");
        }
    }

    /**
     * 관광공사 응답(JSON)을 숙소 목록으로. 결과가 없으면 items가 빈 문자열로 오고, 한 건이면 배열이 아니라 객체로 온다.
     * 한도 초과 등 게이트웨이 오류는 response 없이 resultCode만 오기도 한다. 모양이 예상과 다르면 500 대신 Unavailable로 알린다.
     */
    static List<Lodging> parse(String text) throws Unavailable {
        try {
            if (text == null || !text.strip().startsWith("{")) throw new IllegalStateException("not JSON");
            JsonObject top = JsonParser.parseString(text).getAsJsonObject();
            JsonElement response = top.get("response");
            if (response == null || !response.isJsonObject()) {
                String code = string(top, "resultCode");
                throw new Unavailable("관광공사 숙소 정보를 지금 불러올 수 없어요" + (code.isEmpty() ? "" : " (" + code + ")") + ". 잠시 후 다시 시도해주세요.");
            }
            JsonObject root = response.getAsJsonObject();
            JsonObject header = object(root, "header");
            String code = header == null ? "" : string(header, "resultCode");
            if (!code.isEmpty() && !"0000".equals(code)) throw new Unavailable("관광공사 숙소 정보를 지금 불러올 수 없어요 (" + code + ").");
            JsonObject body = object(root, "body");
            JsonObject items = body == null ? null : object(body, "items");
            JsonElement list = items == null ? null : items.get("item");
            if (list == null || list.isJsonNull()) return List.of();
            return lodgings(list);
        } catch (RuntimeException e) {
            throw new Unavailable("관광공사 숙소 정보를 읽지 못했어요. 잠시 후 다시 시도해주세요.");
        }
    }

    private static List<Lodging> lodgings(JsonElement list) {
        List<JsonElement> rows = new ArrayList<>();
        if (list.isJsonArray()) for (JsonElement e : list.getAsJsonArray()) rows.add(e); else rows.add(list);
        List<Lodging> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (JsonElement e : rows) {
            if (!e.isJsonObject()) continue;
            JsonObject o = e.getAsJsonObject();
            String id = text(o, "contentid"), name = text(o, "title");
            double lng = number(o, "mapx"), lat = number(o, "mapy");
            if (id.isEmpty() || name.isEmpty() || !NationalAreas.validCoordinates(lat, lng) || !seen.add(id)) continue;
            String address = (text(o, "addr1") + " " + text(o, "addr2")).strip();
            String image = text(o, "firstimage").isEmpty() ? text(o, "firstimage2") : text(o, "firstimage");
            if (image.startsWith("http://")) image = "https://" + image.substring(7);   // 관광공사 이미지 서버는 https도 된다
            double dist = number(o, "dist");
            out.add(new Lodging(id, cut(name, 120), cut(address, 200), lat, lng, cut(text(o, "tel"), 60), image.isEmpty() ? null : cut(image, 500),
                Double.isFinite(dist) ? (int) Math.round(dist) : null));
        }
        return out;
    }

    private static JsonObject object(JsonObject o, String key) {
        return o.has(key) && o.get(key).isJsonObject() ? o.getAsJsonObject(key) : null;
    }
    private static String string(JsonObject o, String key) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString().strip() : "";
    }
    private static String text(JsonObject o, String key) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString().replaceAll("<[^>]*>", "").strip() : "";
    }
    private static double number(JsonObject o, String key) {
        try { return Double.parseDouble(text(o, key)); } catch (NumberFormatException e) { return Double.NaN; }
    }
    private static String cut(String value, int max) { return value.length() <= max ? value : value.substring(0, max); }
}