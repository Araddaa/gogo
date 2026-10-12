package com.gogo.service;

import com.gogo.model.*;
import com.google.gson.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class RouteServiceTest {
    private final RouteService routes = new RouteService(DartBoard.get());
    @Test void nearbyStopsFillFirstDayBeyondThreeWithoutExceedingTimeBudget(){
        var input=snapshot("ONE_NIGHT","BALANCED","CAR");
        for(JsonElement e:input.getAsJsonArray("candidates")){e.getAsJsonObject().addProperty("latitude",35.16);e.getAsJsonObject().addProperty("longitude",129.16);}
        var route=routes.plan(input,null,(a,b,c,d,t)->new RouteService.Timing(1,5,"도로 실측"));
        assertEquals(5,route.getDays().get(0).getStops().size());
        assertEquals(5,route.getDays().get(1).getStops().size());
        for(var day:route.getDays())assertTrue(day.getEnd().compareTo("18:00")<=0);
    }

    @Test void dayWithLodgingReservesTransferTimeAndIncludesHotelInDayLinkAndBounds(){
        var input=snapshot("ONE_NIGHT","BALANCED","CAR");
        input.add("routeLodgings",JsonParser.parseString("{\"1\":{\"contentId\":\"1\",\"name\":\"먼 숙소\",\"address\":\"강원\",\"tel\":\"\",\"lat\":37.20,\"lng\":128.50}}"));
        // 관광지 사이는 5분, 숙소까지는 2시간 30분.
        var route=routes.plan(input,null,(a,b,c,d,t)->new RouteService.Timing(c==37.20?60:1,c==37.20?150:5,"도로 실측"));
        RouteDay first=route.getDays().get(0);
        assertNotNull(first.getLodging());
        assertEquals(first.getLodging().getArrive(),first.getEnd(),"숙소를 정한 날은 숙소 도착이 하루의 끝");
        assertTrue(first.getEnd().compareTo(first.getStops().get(first.getStops().size()-1).getLeave())>0);
        assertTrue(first.getEnd().compareTo("18:00")<=0,first.getEnd());
        assertTrue(first.getDayUrl().endsWith(",37.200000,128.500000"),first.getDayUrl());
        assertTrue(route.getDays().get(1).getDayUrl().contains(",37.200000,128.500000/"));
        assertEquals("먼 숙소",route.getDays().get(1).getMorningFrom());
        var bounds=routes.viewBox(route);var hotel=first.getLodging();
        assertTrue(hotel.getX()>bounds[0]&&hotel.getX()<bounds[0]+bounds[2]);
        assertTrue(hotel.getY()>bounds[1]&&hotel.getY()<bounds[1]+bounds[3]);
        assertNull(route.getDays().get(1).getLodging());
        assertTrue(route.getNotes().stream().noneMatch(n->n.startsWith("2일차는 숙소 도착")));
    }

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
        assertEquals(10, route.getStopCount());
        assertTrue(route.getDays().get(0).getStops().size()>3);
        for (RouteDay day : route.getDays()) assertTrue(day.getEnd().compareTo("18:00")<=0);
        assertEquals(1L, route.getDays().get(0).getStops().get(0).getPlaceId(), "기본 출발지는 추천 1순위");
        assertEquals("강원 2박 3일 여행 루트", route.getTitle());

        TripRoute dayTrip = routes.plan(snapshot("DAY_TRIP", "RELAXED", "PUBLIC"), null);
        assertEquals(1, dayTrip.getDays().size());
        assertTrue(dayTrip.getStopCount()>=2&&dayTrip.getStopCount()<=4);
    }

    @Test void orderingNeverTakesALongerPathThanTheRecommendationOrder() {
        TripRoute route = routes.plan(snapshot("TWO_NIGHTS", "BALANCED", "CAR"), null);
        List<RouteStop> stops = route.getDays().stream().flatMap(d -> d.getStops().stream()).toList();
        double planned = 0, naive = 0;
        for (int i = 1; i < stops.size(); i++) planned += TravelRules.distanceKm(stops.get(i - 1).getLatitude(), stops.get(i - 1).getLongitude(), stops.get(i).getLatitude(), stops.get(i).getLongitude());
        List<RouteService.Spot> byRank = RouteService.spots(snapshot("TWO_NIGHTS", "BALANCED", "CAR"));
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
        assertTrue(first.getDayUrl().matches("https://map\\.kakao\\.com/link/by/car(/[^/,]+,\\d+\\.\\d{6},\\d+\\.\\d{6}){"+first.getStops().size()+"}"), first.getDayUrl());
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

    @Test void nationwideDayTripKeepsOnlyStopsThatFitBeforeEvening() {
        JsonObject input = snapshot("DAY_TRIP", "BUSY", "PUBLIC");
        input.add("candidates", JsonParser.parseString("""
            [{"placeId":1,"name":"서울","latitude":37.5665,"longitude":126.9780},
             {"placeId":2,"name":"강릉","latitude":37.7519,"longitude":128.8761},
             {"placeId":3,"name":"부산","latitude":35.1796,"longitude":129.0756},
             {"placeId":4,"name":"제주","latitude":33.4996,"longitude":126.5312}]
            """));
        TripRoute route = routes.plan(input, null);
        assertEquals(1, route.getStopCount());
        assertEquals(3, route.getUnused().size());
        assertEquals(1L, route.getStartPlaceId());
        assertEquals("11:00", route.getDays().get(0).getEnd());
        assertEquals("0분", route.getMoveText(), "제외한 구간은 합계에도 들어가지 않는다");
        assertTrue(route.getNotes().stream().anyMatch(n -> n.contains("3곳") && n.contains("하루 안")));
        assertEquals(4, routes.planForRouting(input, null).getStopCount(), "경로를 받을 때는 먼 후보도 먼저 확인한다");
    }

    @Test void visitsThatOnlyOverflowTodayMoveToTheNextMorning() {
        TripRoute route = routes.plan(snapshot("ONE_NIGHT", "BALANCED", "CAR"), null,
            (aLat, aLng, bLat, bLng, transit) -> new RouteService.Timing(50, 180, "도로 실측"));
        assertEquals(2, route.getDays().size());
        assertEquals(2, route.getDays().get(0).getStops().size());
        RouteDay second = route.getDays().get(1);
        assertEquals("10:00", second.getStart(), "첫 방문 도착이 아닌 아침 이동 출발 시각");
        assertEquals("13:00", second.getStops().get(0).getArrive());
        assertTrue(second.getStops().get(0).isOvernightLeg());
        assertNotNull(second.getOvernightUrl());
        assertEquals(3, route.getStopCount());
        assertEquals(7, route.getUnused().size());
        assertTrue(route.getNotes().stream().anyMatch(n -> n.contains("18:00") && n.contains("7곳")));
        for (RouteDay day : route.getDays()) {
            assertTrue(day.getEnd().compareTo("18:00") <= 0);
            String leave = "10:00";
            for (RouteStop stop : day.getStops()) {
                assertTrue(stop.getArrive().compareTo(leave) >= 0);
                assertTrue(stop.getLeave().compareTo(stop.getArrive()) > 0);
                leave = stop.getLeave();
            }
        }
    }

    @Test void anUnreachableCandidateDoesNotBlockLaterNearbyPlaces() {
        JsonObject input = snapshot("DAY_TRIP", "BUSY", "CAR");
        // 선상에 놓아 최적 방문 순서를 1,2,3,4로 고정한다.
        JsonArray places = new JsonArray();
        for (int i = 1; i <= 4; i++) {
            JsonObject p = new JsonObject(); p.addProperty("placeId", i); p.addProperty("name", "장소" + i);
            p.addProperty("latitude", 35.0 + i * .001); p.addProperty("longitude", 129.0); places.add(p);
        }
        input.add("candidates", places);
        TripRoute route = routes.plan(input, null, (aLat, aLng, bLat, bLng, transit) ->
            new RouteService.Timing(1, Math.abs(bLat - 35.002) < 1e-9 ? 600 : 20, "도로 실측"));
        assertEquals(List.of(1L, 3L, 4L), route.getDays().get(0).getStops().stream().map(RouteStop::getPlaceId).toList());
        assertEquals(List.of(2L), route.getUnused().stream().map(TripRoute.Candidate::placeId).toList());
        assertEquals("40분", route.getMoveText());
        assertEquals(2, route.getDays().get(0).getLegUrls().size());
    }

    @Test void everyMorningLegHasALinkEvenWhenEachDayHasOnlyOneStop() {
        JsonObject input = snapshot("LONG_TRIP", "BUSY", "CAR");
        JsonArray places = input.getAsJsonArray("candidates");
        while (places.size() > 4) places.remove(places.size() - 1);
        TripRoute route = routes.plan(input, null, (aLat, aLng, bLat, bLng, transit) -> new RouteService.Timing(2, 10, "도로 실측"));
        assertEquals(4, route.getDays().size());
        assertNull(route.getDays().get(0).getOvernightUrl());
        for (int i = 1; i < 4; i++) {
            RouteDay day = route.getDays().get(i);
            RouteStop from = route.getDays().get(i - 1).getStops().get(0), to = day.getStops().get(0);
            assertEquals(1, day.getStops().size());
            assertEquals("10:00", day.getStart());
            assertEquals("10:10", to.getArrive());
            assertEquals(day.getOvernightUrl(), day.getDayUrl(), "하루 자동차 링크도 아침 이동을 포함한다");
            assertTrue(day.getOvernightUrl().contains(String.format(Locale.ROOT, ",%.6f,%.6f/", from.getLatitude(), from.getLongitude())));
            assertTrue(day.getOvernightUrl().endsWith(String.format(Locale.ROOT, ",%.6f,%.6f", to.getLatitude(), to.getLongitude())));
        }
        assertEquals("30분", route.getMoveText());
    }

    @Test void visitFinishingExactlyAtSixIsAllowedAndHugeTimesCannotOverflow() {
        JsonObject input = snapshot("DAY_TRIP", "BUSY", "CAR");
        TripRoute atLimit = routes.plan(input, null, (aLat, aLng, bLat, bLng, transit) -> new RouteService.Timing(1, 80, "도로 실측"));
        assertEquals(4, atLimit.getStopCount());
        assertEquals("18:00", atLimit.getDays().get(0).getEnd());
        TripRoute huge = routes.plan(input, null, (aLat, aLng, bLat, bLng, transit) -> new RouteService.Timing(1, Integer.MAX_VALUE, "도로 실측"));
        assertEquals(1, huge.getStopCount());
        assertEquals("11:00", huge.getDays().get(0).getEnd());
    }
}
