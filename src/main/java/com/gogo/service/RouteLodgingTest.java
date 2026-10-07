package com.gogo.service;

import com.gogo.config.ApiException;
import com.gogo.model.*;
import com.google.gson.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** 여행 루트의 숙소: 그날 마지막 방문지 → 숙소 → 다음 날 아침 출발. 관광공사 응답 읽기와 세션 고르기. */
class RouteLodgingTest {
    private final RouteService routes = new RouteService(DartBoard.get());

    /** 강릉 바닷가 6곳, 1박 2일 느긋하게(하루 4곳) → 2일로 나뉜다. */
    private static JsonObject gangneung(String period) {
        Object[][] places = {
            {1, "경포해변", 37.8055, 128.9086}, {2, "강문해변", 37.7952, 128.9187}, {3, "안목해변", 37.7717, 128.9477},
            {4, "오죽헌", 37.7792, 128.8781}, {5, "주문진항", 37.8930, 128.8260}, {6, "소돌아들바위", 37.9055, 128.8267},
        };
        JsonArray candidates = new JsonArray();
        for (Object[] p : places) {
            JsonObject c = new JsonObject();
            c.addProperty("placeId", (int) p[0]); c.addProperty("name", (String) p[1]);
            c.addProperty("latitude", (double) p[2]); c.addProperty("longitude", (double) p[3]);
            c.addProperty("provinceName", "강원"); c.addProperty("regionName", "강릉시"); c.addProperty("address", "강원특별자치도 강릉시");
            c.add("themes", JsonParser.parseString("[\"SEA\"]"));
            candidates.add(c);
        }
        JsonObject condition = new JsonObject();
        condition.addProperty("periodCode", period); condition.addProperty("travelStyleCode", "RELAXED"); condition.addProperty("transportCode", "CAR");
        JsonObject snapshot = new JsonObject();
        snapshot.add("candidates", candidates); snapshot.add("tripCondition", condition);
        return snapshot;
    }
    private static JsonObject withLodging(JsonObject snapshot, String night, String name, double lat, double lng) {
        JsonObject l = new JsonObject();
        l.addProperty("contentId", "H" + night); l.addProperty("name", name); l.addProperty("address", "강릉시 어딘가");
        l.addProperty("tel", "033-000-0000"); l.addProperty("lat", lat); l.addProperty("lng", lng);
        JsonObject all = snapshot.has("routeLodgings") ? snapshot.getAsJsonObject("routeLodgings") : new JsonObject();
        all.add(night, l);
        snapshot.add("routeLodgings", all);
        return snapshot;
    }

    @Test void lodgingEndsTheDayAndStartsTheNextMorning() {
        TripRoute plain = routes.plan(gangneung("ONE_NIGHT"), null);
        assertEquals(2, plain.getDays().size());
        assertNull(plain.getDays().get(0).getLodging());

        TripRoute route = routes.plan(withLodging(gangneung("ONE_NIGHT"), "1", "바다숙소", 37.7900, 128.9150), null);
        RouteDay first = route.getDays().get(0), second = route.getDays().get(1);
        RouteLodging lodging = first.getLodging();
        assertNotNull(lodging, "1일차 밤 숙소");
        assertEquals("바다숙소", lodging.getName());
        assertEquals(1, lodging.getNight());
        assertTrue(lodging.getLegMinutes() > 0);
        assertTrue(lodging.getArrive().compareTo(first.getEnd()) > 0, "숙소 도착은 마지막 방문지를 떠난 뒤");
        assertTrue(lodging.getUrl().startsWith("https://map.kakao.com/link/by/car/"));
        assertTrue(lodging.getSearchUrl().startsWith("https://map.kakao.com/link/search/"));

        assertEquals("바다숙소", second.getMorningFrom(), "다음 날은 숙소에서 출발");
        RouteStop morning = second.getStops().get(0);
        assertTrue(morning.isOvernightLeg());
        double fromLodging = TravelRules.distanceKm(37.7900, 128.9150, morning.getLatitude(), morning.getLongitude()) * RouteService.ROAD_FACTOR;
        assertEquals(fromLodging, morning.getLegKm(), 1e-6, "아침 이동은 숙소에서 첫 방문지까지");
        assertTrue(second.getOvernightUrl().contains("%EB%B0%94%EB%8B%A4%EC%88%99%EC%86%8C"), "아침 길찾기는 숙소에서 출발");
        assertNull(second.getLodging(), "마지막 날엔 숙소가 없다");

        // 같은 장소를 같은 순서로 돌고, 숙소 이동만큼 하루 이동이 늘어난다.
        assertEquals(plain.getStopCount(), route.getStopCount());
        assertTrue(route.getMoveText() != null);
    }

    @Test void lodgingForTheLastNightOrADayTripIsIgnored() {
        TripRoute dayTrip = routes.plan(withLodging(gangneung("DAY_TRIP"), "1", "숙소", 37.79, 128.91), null);
        assertEquals(1, dayTrip.getDays().size());
        assertNull(dayTrip.getDays().get(0).getLodging(), "당일치기는 밤이 없다");

        TripRoute route = routes.plan(withLodging(gangneung("ONE_NIGHT"), "2", "둘째날숙소", 37.79, 128.91), null);
        for (RouteDay day : route.getDays()) assertNull(day.getLodging(), "2박째가 없는 1박 2일");
    }

    @Test void brokenLodgingEntriesDoNotBreakTheRoute() {
        JsonObject snapshot = withLodging(gangneung("ONE_NIGHT"), "1", "바다 밖", 10, 10);   // 국내 좌표가 아님
        snapshot.getAsJsonObject("routeLodgings").add("x", new JsonPrimitive("엉터리"));
        TripRoute route = routes.plan(snapshot, null);
        assertEquals(2, route.getDays().size());
        assertNull(route.getDays().get(0).getLodging());
        assertNull(route.getDays().get(1).getMorningFrom());
    }

    @Test void farLodgingAddsANote() {
        TripRoute route = routes.plan(withLodging(gangneung("ONE_NIGHT"), "1", "서울숙소", 37.5665, 126.9780), null);
        assertNotNull(route.getDays().get(0).getLodging());
        assertTrue(route.getNotes().stream().anyMatch(n -> n.contains("서울숙소") && n.contains("떨어져")));
    }

    @Test void tourApiResponsesAreRead() throws Exception {
        String many = """
            {"response":{"header":{"resultCode":"0000","resultMsg":"OK"},"body":{"items":{"item":[
              {"contentid":"1001","title":"경포 호텔","addr1":"강원특별자치도 강릉시","addr2":"101","mapx":"128.9086","mapy":"37.8055","tel":"033-1","firstimage":"http://tong.visitkorea.or.kr/a.jpg","dist":"321.7"},
              {"contentid":"1001","title":"중복","mapx":"128.9","mapy":"37.8"},
              {"contentid":"1002","title":"<b>바다</b> 펜션","addr1":"강릉","mapx":"0","mapy":"0"},
              {"contentid":"1003","title":"솔향 게스트하우스","addr1":"강릉","mapx":"128.89","mapy":"37.76","firstimage":"","firstimage2":"https://x/b.jpg"}
            ]},"numOfRows":20,"pageNo":1,"totalCount":4}}}""";
        List<LodgingService.Lodging> items = LodgingService.parse(many);
        assertEquals(2, items.size(), "중복·좌표 없는 숙소는 뺀다");
        assertEquals("경포 호텔", items.get(0).name());
        assertEquals("강원특별자치도 강릉시 101", items.get(0).address());
        assertEquals("https://tong.visitkorea.or.kr/a.jpg", items.get(0).imageUrl(), "http 이미지는 https로");
        assertEquals(Integer.valueOf(322), items.get(0).distanceMeters());
        assertEquals("https://x/b.jpg", items.get(1).imageUrl());
        assertNull(items.get(1).distanceMeters());

        String one = """
            {"response":{"header":{"resultCode":"0000"},"body":{"items":{"item":{"contentid":"7","title":"한 곳","mapx":"127.0","mapy":"37.5"}},"totalCount":1}}}""";
        assertEquals(1, LodgingService.parse(one).size(), "한 건이면 배열이 아니라 객체로 온다");

        String none = """
            {"response":{"header":{"resultCode":"0000"},"body":{"items":"","numOfRows":20,"pageNo":1,"totalCount":0}}}""";
        assertTrue(LodgingService.parse(none).isEmpty(), "결과가 없으면 items가 빈 문자열");

        assertThrows(LodgingService.Unavailable.class, () -> LodgingService.parse("{\"response\":{\"header\":{\"resultCode\":\"30\",\"resultMsg\":\"SERVICE KEY IS NOT REGISTERED\"}}}"));
        assertThrows(LodgingService.Unavailable.class, () -> LodgingService.parse("<OpenAPI_ServiceResponse>ERROR</OpenAPI_ServiceResponse>"));
    }

    @Test void onlyShownLodgingsCanBeChosen() {
        FakeSession session = new FakeSession();
        var hotel = new LodgingService.Lodging("1001", "경포 호텔", "강릉", 37.8, 128.9, "033-1", null, 300);
        assertThrows(ApiException.class, () -> RouteLodgings.choose(session, "1", "1001"), "보여준 적 없는 숙소");

        RouteLodgings.remember(session, List.of(hotel));
        RouteLodgings.choose(session, "1", "1001");
        JsonObject chosen = RouteLodgings.chosen(session);
        assertEquals("경포 호텔", chosen.getAsJsonObject("1").get("name").getAsString());
        assertEquals(37.8, chosen.getAsJsonObject("1").get("lat").getAsDouble(), 1e-9);

        assertThrows(ApiException.class, () -> RouteLodgings.choose(session, "4", "1001"), "밤은 1~3");
        assertThrows(ApiException.class, () -> RouteLodgings.choose(session, "x", "1001"));

        RouteLodgings.clear(session, "1");
        assertNull(RouteLodgings.chosen(session), "다 빼면 세션에서 지운다");
    }

    /** 테스트용 세션: 속성만 다룬다. */
    static final class FakeSession implements jakarta.servlet.http.HttpSession {
        private final Map<String, Object> attributes = new HashMap<>();
        @Override public Object getAttribute(String name) { return attributes.get(name); }
        @Override public void setAttribute(String name, Object value) { attributes.put(name, value); }
        @Override public void removeAttribute(String name) { attributes.remove(name); }
        // 아래는 쓰지 않는다.
        @Override public long getCreationTime() { return 0; }
        @Override public String getId() { return "test"; }
        @Override public long getLastAccessedTime() { return 0; }
        @Override public jakarta.servlet.ServletContext getServletContext() { return null; }
        @Override public void setMaxInactiveInterval(int interval) { }
        @Override public int getMaxInactiveInterval() { return 0; }
        @Override public Enumeration<String> getAttributeNames() { return Collections.enumeration(attributes.keySet()); }
        @Override public void invalidate() { attributes.clear(); }
        @Override public boolean isNew() { return false; }
    }
}