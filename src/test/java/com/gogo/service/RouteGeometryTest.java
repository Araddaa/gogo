package com.gogo.service;

import com.gogo.model.*;
import com.google.gson.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class RouteGeometryTest {
    @Test void concurrentAndDuplicateLegRequestsShareOneFetchAndThenUseCache()throws Exception{
        var calls=new java.util.concurrent.atomic.AtomicInteger();
        var entered=new java.util.concurrent.CountDownLatch(1);var release=new java.util.concurrent.CountDownLatch(1);
        var path=new RouteGeometryService.Path(1,2,new double[][]{{12.345,45.678},{12.346,45.679}});
        var service=new RouteGeometryService((profile,leg)->{
            calls.incrementAndGet();entered.countDown();
            try{assertTrue(release.await(2,java.util.concurrent.TimeUnit.SECONDS));}catch(InterruptedException e){throw new RuntimeException(e);}
            return path;
        });
        var a=new RouteGeometryService.Point(12.345,45.678);var b=new RouteGeometryService.Point(12.346,45.679);
        var pair=new RouteGeometryService.Point[]{a,b};var executor=java.util.concurrent.Executors.newFixedThreadPool(2);
        try{
            var first=executor.submit(()->service.fetch(List.of(pair,pair),RouteGeometryService.Profile.ROAD));
            assertTrue(entered.await(2,java.util.concurrent.TimeUnit.SECONDS));
            assertTrue(RouteGeometryService.pending(RouteGeometryService.Profile.ROAD,a,b));
            var second=executor.submit(()->service.fetch(Collections.singletonList(pair),RouteGeometryService.Profile.ROAD));
            release.countDown();
            assertEquals(path,first.get(2,java.util.concurrent.TimeUnit.SECONDS).get(RouteGeometryService.key(RouteGeometryService.Profile.ROAD,a,b)));
            assertEquals(path,second.get(2,java.util.concurrent.TimeUnit.SECONDS).get(RouteGeometryService.key(RouteGeometryService.Profile.ROAD,a,b)));
            assertEquals(path,service.fetch(Collections.singletonList(pair),RouteGeometryService.Profile.ROAD).get(RouteGeometryService.key(RouteGeometryService.Profile.ROAD,a,b)));
            assertEquals(1,calls.get());assertFalse(RouteGeometryService.pending(RouteGeometryService.Profile.ROAD,a,b));
        }finally{release.countDown();executor.shutdownNow();}
    }
    @Test void osrmResponsesBecomeLatLngPathsWithDistanceAndMinutes() {
        String body = """
            {"code":"Ok","routes":[{"distance":1523.4,"duration":130.2,
              "geometry":{"type":"LineString","coordinates":[[126.55430,33.24700],[126.55000,33.24500],[126.54800,33.24200],[126.54510,33.23960]]}}]}
            """;
        var path = RouteGeometryService.parse(body);
        assertEquals(1.5234, path.km(), 1e-9);
        assertEquals(3, path.minutes(), "130초는 3분으로 올림");
        assertArrayEquals(new double[]{33.247, 126.5543}, path.coords()[0], 1e-9, "[위도, 경도] 순서");
        assertArrayEquals(new double[]{33.2396, 126.5451}, path.coords()[path.coords().length - 1], 1e-9);
        assertNull(RouteGeometryService.parse("{\"code\":\"NoRoute\",\"routes\":[]}"));
        assertNull(RouteGeometryService.parse("not json"));
    }

    @Test void nearlyStraightPointsAreDroppedButCornersStay() {
        double[][] line = {{37.0, 127.0}, {37.00001, 127.001}, {37.0, 127.002}, {37.01, 127.002}};
        double[][] simple = RouteGeometryService.simplify(line, .00003);
        assertEquals(3, simple.length, "거의 직선인 중간 점은 빼고 모퉁이는 남긴다");
        assertArrayEquals(line[2], simple[1], 1e-12);
    }

    @Test void backtrackingBeyondAnEndpointAndClosedLoopsArePreserved() {
        double[][] backtrack = {{37, 127}, {37, 127.02}, {37, 127.01}};
        assertEquals(3, RouteGeometryService.simplify(backtrack, .00003).length);
        double[][] beforeStart = {{37, 127}, {37, 126.99}, {37, 127.01}};
        assertEquals(3, RouteGeometryService.simplify(beforeStart, .00003).length);
        double[][] loop = {{37, 127}, {37, 127.02}, {37, 127}};
        assertEquals(3, RouteGeometryService.simplify(loop, .00003).length);
        double[][] duplicates = {{37, 127}, {37, 127}, {37, 127}};
        assertEquals(2, RouteGeometryService.simplify(duplicates, .00003).length);
    }

    @Test void offlineServiceReturnsNothingSoTheRouteFallsBackToEstimates() {
        var offline = new RouteGeometryService(java.net.http.HttpClient.newHttpClient(), false);
        var legs = List.<RouteGeometryService.Point[]>of(new RouteGeometryService.Point[]{new RouteGeometryService.Point(1, 2), new RouteGeometryService.Point(3, 4)});
        assertTrue(offline.fetch(legs, RouteGeometryService.Profile.ROAD).isEmpty());
    }

    @Test void measuredLegTimesReplaceEstimatesWithoutChangingTheVisitOrder() {
        JsonObject snapshot = new JsonObject();
        JsonArray candidates = new JsonArray();
        double[][] points = {{33.2470, 126.5543}, {33.2396, 126.5451}, {33.2449, 126.5714}, {33.2519, 126.5603}};
        for (int i = 0; i < points.length; i++) {
            JsonObject c = new JsonObject();
            c.addProperty("placeId", i + 1); c.addProperty("name", "장소" + (i + 1));
            c.addProperty("latitude", points[i][0]); c.addProperty("longitude", points[i][1]);
            candidates.add(c);
        }
        JsonObject condition = new JsonObject();
        condition.addProperty("periodCode", "DAY_TRIP"); condition.addProperty("travelStyleCode", "BUSY"); condition.addProperty("transportCode", "CAR");
        snapshot.add("candidates", candidates); snapshot.add("tripCondition", condition);

        var service = new RouteService(DartBoard.get());
        TripRoute estimate = service.plan(snapshot, null);
        TripRoute measured = service.plan(snapshot, null, (aLat, aLng, bLat, bLng, transit) -> new RouteService.Timing(7.5, 25, "도로 실측"));
        List<Long> a = estimate.getDays().get(0).getStops().stream().map(RouteStop::getPlaceId).toList();
        List<Long> b = measured.getDays().get(0).getStops().stream().map(RouteStop::getPlaceId).toList();
        assertEquals(a, b, "방문 순서는 같다");
        RouteStop second = measured.getDays().get(0).getStops().get(1);
        assertEquals(25, second.getLegMinutes());
        assertEquals("도로 실측", second.getLegSource());
        assertEquals("11:25", second.getArrive(), "10:00 + 머무름 60분 + 이동 25분");
        assertEquals("추정", estimate.getDays().get(0).getStops().get(1).getLegSource());
    }
}
