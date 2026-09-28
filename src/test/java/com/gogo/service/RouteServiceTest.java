package com.gogo.service;

import com.gogo.model.*;
import com.google.gson.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class RouteServiceTest {
    private final RouteService routes = new RouteService(DartBoard.get());

    /** 강원 동해안 9곳 + 멀리 떨어진 춘천 1곳. 추천 순위는 일부러 남북으로 뒤섞었다. */
    private static JsonObject snapshot(String period, String style, String transport) {
        Object[][] places = {
            {1, "경포해변", 37.8055, 128.9086}, {2, "정동진", 37.6898, 129.0343}, {3, "주문진항", 37.8930, 128.8260},
            {4, "안목해변", 37.7717, 128.9477}, {5, "오죽헌", 37.7792, 128.8781}, {6, "강문해변", 37.7952, 128.9187},
            {7, "소돌아들바위", 37.9055, 128.8267}, {8, "하슬라아트월드", 37.7052, 129.0158}, {9, "강릉중앙시장", 37.7547, 128.8984},
            {10, "소양강스카이워크", 37.8948, 127.7338},
        };
        JsonArray candidates = new JsonArray();
        for (Object[] p : places) {
            JsonObject c = new JsonObject();
            c.addProperty("placeId", (int) p[0]); c.addProperty("name", (String) p[1]);
            c.addProperty("latitude", (double) p[2]); c.addProperty("longitude", (double) p[3]);
            c.addProperty("provinceName", "강원"); c.addProperty("regionName", "강원"); c.addProperty("address", "강원특별자치도");
            c.add("themes", JsonParser.parseString("[\"SEA\",\"FOOD\"]"));
            candidates.add(c);
        }
        JsonObject condition = new JsonObject();
        condition.addProperty("periodCode", period); condition.addProperty("travelStyleCode", style); condition.addProperty("transportCode", transport);
        JsonObject snapshot = new JsonObject();
        snapshot.add("candidates", candidates); snapshot.add("tripCondition", condition);
        return snapshot;
    }

    @Test void periodAndStyleDecideDaysAndStopsAndTheFarOutlierIsLeftOut() {
        TripRoute route = routes.plan(snapshot("TWO_NIGHTS", "BALANCED", "CAR"), null);
        assertEquals(3, route.getDays().size());
        assertEquals(9, route.getStopCount());
        for (RouteDay day : route.getDays()) assertEquals(3, day.getStops().size());
        assertTrue(route.getUnused().stream().anyMatch(p -> p.name().equals("소양강스카이워크")), "130km 떨어진 곳은 동해안 루트에서 빠진다");
        assertEquals(1L, route.getDays().get(0).getStops().get(0).getPlaceId(), "기본 출발지는 추천 1순위");
        assertEquals("강원 2박 3일 여행 루트", route.getTitle());

        TripRoute dayTrip = routes.plan(snapshot("DAY_TRIP", "RELAXED", "PUBLIC"), null);
        assertEquals(1, dayTrip.getDays().size());
        assertEquals(2, dayTrip.getStopCount());
    }

    @Test void orderingNeverTakesALongerPathThanTheRecommendationOrder() {
        TripRoute route = routes.plan(snapshot("TWO_NIGHTS", "BALANCED", "CAR"), null);
        List<RouteStop> stops = route.getDays().stream().flatMap(d -> d.getStops().stream()).toList();
        double planned = 0, naive = 0;
        for (int i = 1; i < stops.size(); i++) planned += TravelRules.distanceKm(stops.get(i - 1).getLatitude(), stops.get(i - 1).getLongitude(), stops.get(i).getLatitude(), stops.get(i).getLongitude());
        List<RouteService.Spot> byRank = RouteService.spots(snapshot("TWO_NIGHTS", "BALANCED", "CAR")).subList(0, 9);
        naive = RouteService.length(byRank);
        assertTrue(planned < naive, planned + " < " + naive);
        // 2-opt 결과는 출발지가 그대로이고 모든 곳을 한 번씩만 지난다.
        List<RouteService.Spot> improved = RouteService.improve(byRank);
        assertEquals(byRank.get(0), improved.get(0));
        assertEquals(new HashSet<>(byRank), new HashSet<>(improved));
        assertTrue(RouteService.length(improved) <= RouteService.length(byRank) + 1e-9);
    }

    @Test void scheduleTimesMoveForwardAndStartCanBeChosen() {
        TripRoute route = routes.plan(snapshot("ONE_NIGHT", "BUSY", "PUBLIC"), 3L);
        assertEquals(3L, route.getStartPlaceId());
        assertEquals(3L, route.getDays().get(0).getStops().get(0).getPlaceId());
        for (RouteDay day : route.getDays()) {
            assertEquals(day.getStops().get(0).getArrive().compareTo("10:00") >= 0, true);
            String last = "00:00";
            for (RouteStop s : day.getStops()) {
                assertTrue(s.getArrive().compareTo(last) >= 0 && s.getLeave().compareTo(s.getArrive()) > 0, s.getName());
                last = s.getLeave();
            }
            assertNull(day.getDayUrl(), "대중교통은 경유지를 지원하지 않아 하루 링크가 없다");
            assertEquals(day.getStops().size() - 1, day.getLegUrls().size());
            day.getLegUrls().forEach(url -> assertTrue(url.startsWith("https://map.kakao.com/link/by/traffic/"), url));
        }
        assertTrue(route.getDays().get(1).getStops().get(0).isOvernightLeg());
    }

    @Test void carRoutesLinkTheWholeDayAndTheMapFramesEveryStop() {
        TripRoute route = routes.plan(snapshot("ONE_NIGHT", "BALANCED", "RENTAL"), null);
        RouteDay first = route.getDays().get(0);
        assertTrue(first.getDayUrl().matches("https://map\\.kakao\\.com/link/by/car(/[^/,]+,\\d+\\.\\d{6},\\d+\\.\\d{6}){3}"), first.getDayUrl());
        double[] view = routes.viewBox(route);
        for (RouteDay day : route.getDays()) for (RouteStop s : day.getStops()) {
            assertTrue(s.getX() > view[0] && s.getX() < view[0] + view[2] && s.getY() > view[1] && s.getY() < view[1] + view[3], s.getName());
        }
        assertTrue(view[2] / view[3] <= 4 / 3.0 + 1e-6 && view[3] / view[2] <= 4 / 3.0 + 1e-6);
        assertEquals(5, RouteService.travelMinutes(0, false), "짧은 자동차 이동도 최소 5분");
        assertEquals(30, RouteService.travelMinutes(8.33, true));
    }

    @Test void emptyOrInvalidRecommendationsAreRejected() {
        JsonObject empty = new JsonObject(); empty.add("candidates", new JsonArray());
        assertThrows(com.gogo.config.ApiException.class, () -> routes.plan(empty, null));
        JsonObject foreign = snapshot("DAY_TRIP", "BALANCED", "CAR");
        for (JsonElement c : foreign.getAsJsonArray("candidates")) c.getAsJsonObject().addProperty("latitude", 45.0);
        assertThrows(com.gogo.config.ApiException.class, () -> routes.plan(foreign, null));
    }
}
