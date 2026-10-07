package com.gogo.service;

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
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.Semaphore;

/**
 * 관광공사 음식점(contentTypeId 39)의 메뉴·영업 정보. 상세 창을 열 때 한 번 받아 DB에 저장하고 30일 동안 재사용한다.
 * API 일일 호출 한도를 아끼려고 동시 조회는 2건까지, 실패하면 5분 동안 새로 부르지 않고 저장된 값만 쓴다.
 */
public final class PlaceFoodInfoService {
    public record Target(String sourceCode, String externalId, String contentTypeId) {
        boolean tourApiEatery() { return "KTO_TOURAPI".equals(sourceCode) && "39".equals(contentTypeId) && externalId != null && externalId.matches("\\d{1,20}"); }
    }
    public record FoodInfo(String firstMenu, String treatMenu, String openTime, String restDate, String phone,
                           String packing, String parking, String reservation, Instant fetchedAt) {
        public boolean empty() { return firstMenu == null && treatMenu == null && openTime == null && restDate == null; }
    }
    public interface Store {
        Optional<Target> target(long placeId) throws SQLException;
        Optional<FoodInfo> cached(long placeId) throws SQLException;
        void save(long placeId, FoodInfo info) throws SQLException;
    }
    public interface Fetcher { JsonObject intro(String contentId) throws IOException, InterruptedException; }
    /** 공공데이터포털 일일 호출 한도 초과. 일괄 적재는 이 오류에서 바로 멈춘다. */
    public static final class QuotaException extends IOException { QuotaException(String message) { super(message); } }

    static final Duration FRESH = Duration.ofDays(30), BACKOFF = Duration.ofMinutes(5);
    private final Store store;
    private final Fetcher fetcher;
    private final Clock clock;
    private final Semaphore calls = new Semaphore(2);
    private volatile Instant pausedUntil = Instant.MIN;

    public PlaceFoodInfoService(Store store, Fetcher fetcher, Clock clock) { this.store = store; this.fetcher = fetcher; this.clock = clock; }

    /** 관광공사 음식점이 아니면 비어 있다. API를 쓸 수 없으면 오래된 저장값이라도 돌려준다. */
    public Optional<FoodInfo> lookup(long placeId) throws SQLException {
        var target = store.target(placeId);
        if (target.isEmpty() || !target.get().tourApiEatery()) return Optional.empty();
        var cached = store.cached(placeId);
        Instant now = clock.instant();
        if (cached.isPresent() && cached.get().fetchedAt().plus(FRESH).isAfter(now)) return cached;
        if (fetcher == null || now.isBefore(pausedUntil) || !calls.tryAcquire()) return cached;
        try {
            FoodInfo info = parse(fetcher.intro(target.get().externalId()), now);
            store.save(placeId, info);
            return Optional.of(info);
        } catch (IOException | RuntimeException e) {
            pausedUntil = now.plus(BACKOFF);
            System.err.println("[place-food-info] TourAPI detailIntro2 unavailable: " + e.getMessage());
            return cached;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return cached;
        } finally { calls.release(); }
    }

    public static FoodInfo parse(JsonObject item, Instant fetchedAt) {
        return new FoodInfo(text(item, "firstmenu", 500), text(item, "treatmenu", 1000), text(item, "opentimefood", 500),
            text(item, "restdatefood", 300), text(item, "infocenterfood", 100), text(item, "packing", 200),
            text(item, "parkingfood", 300), text(item, "reservationfood", 300), fetchedAt);
    }

    /** 관광공사 문구의 &lt;br&gt;을 줄바꿈으로, 다른 태그는 지우고 엔티티를 푼다. 빈 값은 null. */
    static String text(JsonObject item, String key, int max) {
        if (item == null || !item.has(key) || !item.get(key).isJsonPrimitive()) return null;
        String value = item.get(key).getAsString().replaceAll("(?i)<br\\s*/?>", "\n").replaceAll("<[^>]*>", "")
            .replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&");
        StringBuilder out = new StringBuilder();
        for (String line : value.split("\n")) {
            line = line.replaceAll("[\\s\\u00A0]+", " ").strip();
            if (!line.isEmpty()) out.append(out.isEmpty() ? "" : "\n").append(line);
        }
        if (out.isEmpty()) return null;
        return out.length() <= max ? out.toString() : out.substring(0, max - 1) + "…";
    }

    /** detailIntro2 호출. 키가 없으면 null을 돌려 저장값만 쓰게 한다. */
    public static Fetcher tourApi(String key) {
        if (key == null || key.isBlank()) return null;
        String encoded = key.strip().matches(".*%[0-9A-Fa-f]{2}.*") ? key.strip() : URLEncoder.encode(key.strip(), StandardCharsets.UTF_8);
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
        return contentId -> {
            String url = "https://apis.data.go.kr/B551011/KorService2/detailIntro2?serviceKey=" + encoded
                + "&MobileOS=ETC&MobileApp=gogo&_type=json&contentTypeId=39&contentId=" + URLEncoder.encode(contentId, StandardCharsets.UTF_8);
            var response = http.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(6)).GET().build(), HttpResponse.BodyHandlers.ofString());
            String body = response.body();
            if (response.statusCode() == 429 || body.contains("LIMITED_NUMBER_OF_SERVICE_REQUESTS")) throw new QuotaException("daily request limit exceeded");
            if (response.statusCode() != 200 || !body.strip().startsWith("{")) throw new IOException("HTTP " + response.statusCode());
            return item(JsonParser.parseString(body).getAsJsonObject());
        };
    }

    /** 응답에서 첫 item. 결과가 없으면 items가 빈 문자열로 오므로 빈 객체를 돌려준다. */
    static JsonObject item(JsonObject root) throws IOException {
        JsonObject response = root.getAsJsonObject("response");
        if (response == null) throw new IOException("Unexpected response");
        String code = response.getAsJsonObject("header").get("resultCode").getAsString();
        if (code.equals("22")) throw new QuotaException("daily request limit exceeded");
        if (!code.equals("0000")) throw new IOException("resultCode " + code);
        JsonElement items = response.getAsJsonObject("body").get("items");
        if (items == null || !items.isJsonObject()) return new JsonObject();
        JsonElement item = items.getAsJsonObject().get("item");
        if (item != null && item.isJsonArray() && !item.getAsJsonArray().isEmpty()) item = item.getAsJsonArray().get(0);
        return item != null && item.isJsonObject() ? item.getAsJsonObject() : new JsonObject();
    }
}
