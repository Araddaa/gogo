package com.gogo.batch;

import com.gogo.config.Database;
import com.gogo.service.*;
import com.google.gson.*;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.sql.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * 한국관광공사 국문 관광정보 서비스_GW(KorService2)의 장소를 MySQL에 저장한다.
 *
 *   mvn -q compile exec:java -Dexec.mainClass=com.gogo.batch.ImportTourApiPlaces                        (DB에 저장)
 *   mvn -q compile exec:java -Dexec.mainClass=com.gogo.batch.ImportTourApiPlaces -Dexec.args=--dry-run  (저장 없이 집계만)
 *
 * - 인증키: .env 또는 환경변수 TOUR_API_KEY (Encoding/Decoding 키 모두 가능)
 * - 받은 원본 페이지는 tmp/tourapi/{날짜}/ 에 저장해 두고, 같은 날 다시 실행하면 재사용한다 (--refresh 로 새로 받기).
 * - SOURCE_CODE='KTO_TOURAPI', EXTERNAL_ID=contentid 로 저장한다. 다시 실행하면 같은 장소는 갱신하고,
 *   전체 수집이 성공했을 때 이번에 받지 못한 관광공사 장소는 비활성(IS_ACTIVE=0) 처리한다 (폐업·삭제 반영).
 * - 기존 공공데이터·큐레이션 장소와 같은 곳(같은 시·도, 비슷한 이름, 500m 이내)은 새로 넣지 않는다.
 * - 수동(MANUAL) 태그, 회원·보관함 자료는 건드리지 않는다. 한 트랜잭션으로 저장하며 실패하면 모두 되돌린다.
 */
public final class ImportTourApiPlaces {
    static final String SOURCE = "KTO_TOURAPI";
    private static final String BASE = "https://apis.data.go.kr/B551011/KorService2/areaBasedList2";
    private static final int ROWS = 1000, CHUNK = 500;

    record Row(String contentId, String contentTypeId, String name, String address, double latitude, double longitude,
               String lcls1, String lcls2, String lcls3, String image, String imageRights, String provinceCode,
               List<String> themes, LocalDateTime modified) {}
    record Existing(String nameKey, double latitude, double longitude) {}

    public static void main(String[] args) throws Exception {
        boolean dryRun = Arrays.asList(args).contains("--dry-run"), refresh = Arrays.asList(args).contains("--refresh");
        String key = Database.settings().getOrDefault("TOUR_API_KEY", "").strip();
        if (key.isEmpty()) throw new IllegalStateException(".env에 TOUR_API_KEY를 넣어주세요.");
        String encodedKey = key.matches(".*%[0-9A-Fa-f]{2}.*") ? key : URLEncoder.encode(key, StandardCharsets.UTF_8);

        Path cache = Path.of("tmp", "tourapi", LocalDate.now().toString());
        Files.createDirectories(cache);
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build();
        Map<String, Integer> fetched = new LinkedHashMap<>();
        List<JsonObject> items = new ArrayList<>();
        for (String type : TourApiMapping.CONTENT_TYPES) {
            int total = Integer.MAX_VALUE, count = 0;
            for (int page = 1; (page - 1) * ROWS < total; page++) {
                JsonObject body = page(http, cache, encodedKey, type, page, refresh);
                total = body.get("totalCount").getAsInt();
                JsonElement list = body.has("items") && body.get("items").isJsonObject() ? body.getAsJsonObject("items").get("item") : null;
                if (list == null) break;
                for (JsonElement e : list.isJsonArray() ? list.getAsJsonArray() : List.of(list)) { items.add(e.getAsJsonObject()); count++; }
            }
            fetched.put(type, count);
            System.out.printf("contentTypeId %s: %d건 수집 (API 전체 %d건)%n", type, count, total);
        }

        Map<String, Integer> skipped = new TreeMap<>();
        Map<String, Row> rows = new LinkedHashMap<>();
        for (JsonObject o : items) {
            String id = text(o, "contentid"), type = text(o, "contenttypeid"), name = TourApiMapping.clean(text(o, "title"));
            String address = TourApiMapping.clean(text(o, "addr1") + " " + text(o, "addr2"));
            double lat = number(o, "mapy"), lng = number(o, "mapx");
            if (id.isEmpty() || name.isEmpty()) { skip(skipped, "이름·ID 없음"); continue; }
            if (!NationalAreas.validCoordinates(lat, lng)) { skip(skipped, "좌표 없음·국외"); continue; }
            String province = TourApiMapping.province(text(o, "lDongRegnCd"), address);
            if (province == null) { skip(skipped, "시·도 판정 불가"); continue; }
            List<String> themes = TourApiMapping.themes(type, text(o, "lclsSystm3"), name);
            if (themes.isEmpty()) { skip(skipped, "여행지 아님(교통·주점·간이음식·일반 쇼핑 등)"); continue; }
            LocalDateTime modified = null;
            try { modified = LocalDateTime.parse(text(o, "modifiedtime"), DateTimeFormatter.ofPattern("yyyyMMddHHmmss")); } catch (RuntimeException ignored) { }
            String image = text(o, "firstimage");
            rows.put(id, new Row(id, type, name, address, lat, lng, text(o, "lclsSystm1"), text(o, "lclsSystm2"), text(o, "lclsSystm3"),
                image.startsWith("http") ? image.replaceFirst("^http:", "https:") : null, text(o, "cpyrhtDivCd"), province, themes, modified));
        }
        Map<String, Integer> byProvince = new TreeMap<>(), byTheme = new TreeMap<>();
        for (Row r : rows.values()) { byProvince.merge(NationalAreas.name(r.provinceCode), 1, Integer::sum); r.themes.forEach(t -> byTheme.merge(t, 1, Integer::sum)); }
        System.out.println("여행지로 변환: " + rows.size() + "곳, 제외: " + skipped);
        System.out.println("시·도별: " + byProvince);
        System.out.println("테마별: " + byTheme);
        if (dryRun) { System.out.println("--dry-run: DB에 저장하지 않았습니다."); return; }

        boolean complete = TourApiMapping.CONTENT_TYPES.stream().allMatch(fetched::containsKey);
        save(new ArrayList<>(rows.values()), complete);
    }

    private static void save(List<Row> rows, boolean complete) throws SQLException {
        Database.initialize();
        try (Connection c = Database.open()) {
            c.setAutoCommit(false);
            try {
                Timestamp syncStart;
                try (var s = c.createStatement(); var r = s.executeQuery("SELECT NOW() - INTERVAL 1 SECOND")) { r.next(); syncStart = r.getTimestamp(1); }
                Map<String, Long> regions = regions(c, rows);
                // 다른 자료(공공데이터·부산 큐레이션)에 이미 있는 장소: 같은 시·도, 비슷한 이름, 500m 이내면 관광공사 쪽을 넣지 않는다.
                Map<String, List<Existing>> others = new HashMap<>();
                Map<String, Long> ours = new HashMap<>();
                try (var s = c.prepareStatement("SELECT p.PLACE_ID,p.SOURCE_CODE,p.EXTERNAL_ID,p.PLACE_NAME,p.LATITUDE,p.LONGITUDE,r.KTO_LDONG_REGN_CD FROM TOURISM_PLACE p JOIN TOURISM_REGION r ON r.REGION_ID=p.REGION_ID");
                     var r = s.executeQuery()) {
                    while (r.next()) {
                        if (SOURCE.equals(r.getString(2))) ours.put(r.getString(3), r.getLong(1));
                        else others.computeIfAbsent(NationalAreas.normalize(r.getString(7)), k -> new ArrayList<>())
                            .add(new Existing(TourApiMapping.nameKey(r.getString(4)), r.getDouble(5), r.getDouble(6)));
                    }
                }
                List<Row> fresh = new ArrayList<>(), known = new ArrayList<>();
                int duplicates = 0;
                for (Row row : rows) {
                    if (ours.containsKey(row.contentId)) { known.add(row); continue; }
                    String key = TourApiMapping.nameKey(row.name);
                    boolean duplicate = key.length() >= 2 && others.getOrDefault(row.provinceCode, List.of()).stream().anyMatch(e ->
                        e.nameKey().length() >= 2 && (e.nameKey().equals(key) || e.nameKey().startsWith(key) || key.startsWith(e.nameKey()))
                        && TravelRules.distanceKm(e.latitude(), e.longitude(), row.latitude, row.longitude) < .5);
                    if (duplicate) duplicates++; else fresh.add(row);
                }

                try (var insert = c.prepareStatement("INSERT INTO TOURISM_PLACE(REGION_ID,SOURCE_CODE,EXTERNAL_ID,PLACE_NAME,ADDRESS,CONTENT_TYPE_ID,LCLS1,LCLS2,LCLS3,LATITUDE,LONGITUDE,IMAGE_URL,IMAGE_COPYRIGHT_CODE,TAG_STATUS,TAG_MAPPING_VERSION,SOURCE_UPDATED_AT,LAST_SYNCED_AT,IS_ACTIVE) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,'AUTO',?,?,NOW(),1)", Statement.RETURN_GENERATED_KEYS);
                     var update = c.prepareStatement("UPDATE TOURISM_PLACE SET REGION_ID=?,PLACE_NAME=?,ADDRESS=?,CONTENT_TYPE_ID=?,LCLS1=?,LCLS2=?,LCLS3=?,LATITUDE=?,LONGITUDE=?,IMAGE_URL=?,IMAGE_COPYRIGHT_CODE=?,TAG_MAPPING_VERSION=?,SOURCE_UPDATED_AT=?,LAST_SYNCED_AT=NOW(),IS_ACTIVE=1 WHERE PLACE_ID=?");
                     var clearAuto = c.prepareStatement("DELETE FROM PLACE_THEME WHERE PLACE_ID=? AND TAG_SOURCE='AUTO'");
                     var tag = c.prepareStatement("INSERT IGNORE INTO PLACE_THEME(PLACE_ID,THEME_CODE,TAG_SOURCE) VALUES(?,?,'AUTO')")) {
                    // 새 장소: 500건씩 묶어 넣고, 돌아온 PLACE_ID 순서대로 테마를 붙인다.
                    for (int from = 0; from < fresh.size(); from += CHUNK) {
                        List<Row> chunk = fresh.subList(from, Math.min(fresh.size(), from + CHUNK));
                        for (Row row : chunk) {
                            int i = 1;
                            insert.setLong(i++, regions.get(row.provinceCode)); insert.setString(i++, SOURCE); insert.setString(i++, row.contentId); insert.setString(i++, cut(row.name, 200));
                            insert.setString(i++, row.address); insert.setString(i++, row.contentTypeId); insert.setString(i++, row.lcls1); insert.setString(i++, row.lcls2); insert.setString(i++, row.lcls3);
                            insert.setDouble(i++, row.latitude); insert.setDouble(i++, row.longitude); insert.setString(i++, row.image); insert.setString(i++, row.imageRights);
                            insert.setString(i++, TourApiMapping.VERSION); insert.setTimestamp(i, row.modified == null ? null : Timestamp.valueOf(row.modified));
                            insert.addBatch();
                        }
                        insert.executeBatch();
                        try (var keys = insert.getGeneratedKeys()) {
                            for (Row row : chunk) {
                                if (!keys.next()) throw new SQLException("Missing generated PLACE_ID");
                                for (String theme : row.themes) { tag.setLong(1, keys.getLong(1)); tag.setString(2, theme); tag.addBatch(); }
                            }
                        }
                        tag.executeBatch();
                        System.out.printf("  새 장소 저장 %d/%d%n", Math.min(fresh.size(), from + CHUNK), fresh.size());
                    }
                    // 이미 있는 관광공사 장소: 내용을 갱신하고 자동(AUTO) 테마만 다시 붙인다.
                    for (int from = 0; from < known.size(); from += CHUNK) {
                        List<Row> chunk = known.subList(from, Math.min(known.size(), from + CHUNK));
                        for (Row row : chunk) {
                            long placeId = ours.get(row.contentId);
                            int i = 1;
                            update.setLong(i++, regions.get(row.provinceCode)); update.setString(i++, cut(row.name, 200)); update.setString(i++, row.address); update.setString(i++, row.contentTypeId);
                            update.setString(i++, row.lcls1); update.setString(i++, row.lcls2); update.setString(i++, row.lcls3); update.setDouble(i++, row.latitude); update.setDouble(i++, row.longitude);
                            update.setString(i++, row.image); update.setString(i++, row.imageRights); update.setString(i++, TourApiMapping.VERSION);
                            update.setTimestamp(i++, row.modified == null ? null : Timestamp.valueOf(row.modified)); update.setLong(i, placeId);
                            update.addBatch();
                            clearAuto.setLong(1, placeId); clearAuto.addBatch();
                            for (String theme : row.themes) { tag.setLong(1, placeId); tag.setString(2, theme); tag.addBatch(); }
                        }
                        update.executeBatch(); clearAuto.executeBatch(); tag.executeBatch();
                        System.out.printf("  기존 장소 갱신 %d/%d%n", Math.min(known.size(), from + CHUNK), known.size());
                    }
                }
                int deactivated = 0;
                if (complete) try (var s = c.prepareStatement("UPDATE TOURISM_PLACE SET IS_ACTIVE=0 WHERE SOURCE_CODE=? AND IS_ACTIVE=1 AND LAST_SYNCED_AT<?")) {
                    s.setString(1, SOURCE); s.setTimestamp(2, syncStart); deactivated = s.executeUpdate();
                }
                c.commit();
                System.out.printf("DB 저장 완료: 새로 %d곳, 갱신 %d곳, 기존 자료와 겹쳐 건너뜀 %d곳, 이번에 없어 비활성 %d곳%n", fresh.size(), known.size(), duplicates, deactivated);
            } catch (Exception e) { c.rollback(); throw e; }
        }
    }

    /** 시·도별 여행 지역(시·군·구 '000')의 REGION_ID. 없으면 만든다. */
    private static Map<String, Long> regions(Connection c, List<Row> rows) throws SQLException {
        Map<String, Long> regions = new HashMap<>();
        try (var s = c.prepareStatement("SELECT KTO_LDONG_REGN_CD, REGION_ID FROM TOURISM_REGION WHERE KTO_LDONG_SIGNGU_CD='000' ORDER BY REGION_ID"); var r = s.executeQuery()) {
            while (r.next()) regions.putIfAbsent(NationalAreas.normalize(r.getString(1)), r.getLong(2));
        }
        try (var insert = c.prepareStatement("INSERT INTO TOURISM_REGION(KTO_LDONG_REGN_CD,KTO_LDONG_SIGNGU_CD,REGION_NAME,IS_SUPPORTED) VALUES(?,'000',?,1) ON DUPLICATE KEY UPDATE REGION_ID=LAST_INSERT_ID(REGION_ID)", Statement.RETURN_GENERATED_KEYS)) {
            for (String province : rows.stream().map(Row::provinceCode).distinct().toList()) {
                if (regions.containsKey(province)) continue;
                insert.setString(1, province); insert.setString(2, NationalAreas.name(province)); insert.executeUpdate();
                try (var k = insert.getGeneratedKeys()) { k.next(); regions.put(province, k.getLong(1)); }
            }
        }
        return regions;
    }

    private static JsonObject page(HttpClient http, Path cache, String key, String type, int page, boolean refresh) throws Exception {
        Path file = cache.resolve("type" + type + "-page" + page + ".json");
        String text;
        if (!refresh && Files.exists(file)) text = Files.readString(file);
        else {
            String url = BASE + "?serviceKey=" + key + "&MobileOS=ETC&MobileApp=gogo&_type=json&arrange=C&numOfRows=" + ROWS + "&pageNo=" + page + "&contentTypeId=" + type;
            HttpResponse<String> response = null;
            for (int attempt = 1; attempt <= 3; attempt++) {
                try { response = http.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(60)).GET().build(), HttpResponse.BodyHandlers.ofString()); break; }
                catch (java.io.IOException e) { if (attempt == 3) throw e; Thread.sleep(2000L * attempt); }
            }
            text = response.body();
            if (response.statusCode() != 200 || !text.strip().startsWith("{"))
                throw new IllegalStateException("관광공사 API 오류 (HTTP " + response.statusCode() + "): " + text.substring(0, Math.min(200, text.length())).replace(key, "***"));
            Files.writeString(file, text);
        }
        JsonObject root = JsonParser.parseString(text).getAsJsonObject().getAsJsonObject("response");
        String code = root.getAsJsonObject("header").get("resultCode").getAsString();
        if (!code.equals("0000")) throw new IllegalStateException("관광공사 API 결과 코드 " + code + ": " + root.getAsJsonObject("header").get("resultMsg").getAsString());
        return root.getAsJsonObject("body");
    }

    private static void skip(Map<String, Integer> skipped, String reason) { skipped.merge(reason, 1, Integer::sum); }
    private static String cut(String value, int max) { return value.length() <= max ? value : value.substring(0, max); }
    private static String text(JsonObject o, String key) { return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString().strip() : ""; }
    private static double number(JsonObject o, String key) { try { return Double.parseDouble(text(o, key)); } catch (NumberFormatException e) { return Double.NaN; } }
}
