package com.gogo.service;

import com.gogo.config.Json;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Read-only audit of the compiled application. Run with the classpath in README.md. */
public final class LodgingWhiteboxAudit {
    public static void main(String[] args) throws Exception {
        List<Map<String, Object>> failures = new ArrayList<>();
        String[] malformed = {"{}", "{\"response\":null}", "{\"response\":{\"header\":[]}}", "{\"response\":{\"header\":{\"resultCode\":null}}}", "{\"response\":{\"body\":[]}}"};
        for (String input : malformed) {
            try {
                LodgingService.parse(input);
            } catch (LodgingService.Unavailable expected) {
                continue;
            } catch (RuntimeException actual) {
                failures.add(Map.of("id", "LODGING-PARSE-01", "input", input, "actual", actual.getClass().getSimpleName(), "expected", "Unavailable or empty results; no uncaught runtime exception"));
            }
        }
        var snapshot = new JsonObject();
        var candidates = new JsonArray();
        for (int i=1; i<=12; i++) {
            var place = new JsonObject();
            place.addProperty("placeId", i); place.addProperty("name", "QA place " + i);
            place.addProperty("latitude", 37.55 + i*.001); place.addProperty("longitude", 126.98);
            candidates.add(place);
        }
        snapshot.add("candidates", candidates);
        var condition = new JsonObject(); condition.addProperty("periodCode", "ONE_NIGHT"); condition.addProperty("travelStyleCode", "BUSY"); condition.addProperty("transportCode", "CAR");
        snapshot.add("tripCondition", condition);
        var lodge = new JsonObject(); lodge.addProperty("name", "QA hotel"); lodge.addProperty("contentId", "1"); lodge.addProperty("lat", 37.55); lodge.addProperty("lng", 126.98);
        var lodges = new JsonObject(); lodges.add("1", lodge); snapshot.add("routeLodgings", lodges);
        var route = new RouteService(DartBoard.get()).plan(snapshot, null, (a,b,c,d,t)->new RouteService.Timing(1,10,"QA"));
        var day = route.getDays().get(0);
        if (day.getLodging() == null) throw new AssertionError("Fixture needs a first-night hotel");
        if (!day.getEnd().equals(day.getLodging().getArrive())) failures.add(Map.of("id", "LODGING-END-01", "dayEnd", day.getEnd(), "hotelArrival", day.getLodging().getArrive(), "expected", "Daily end time includes the hotel leg"));
        System.out.println(Json.GSON.toJson(Map.of("checks", malformed.length+1, "failures", failures)));
    }
}
