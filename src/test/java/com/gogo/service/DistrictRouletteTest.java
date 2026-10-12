package com.gogo.service;

import com.gogo.model.Place;
import com.google.gson.JsonParser;
import jakarta.servlet.http.HttpSession;
import java.lang.reflect.Proxy;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DistrictRouletteTest {
    @Test void pinballUsesServerTicketAndKeepsItsLabelOnRecommendations()throws Exception{
        var board=DartBoard.get();var service=new RecommendationService(List.of(place(1,board.sample("26350"),"해운대"),place(11,board.sample("11110"),"종로")),null);
        var session=session();var body=JsonParser.parseString("{\"style\":\"PINBALL\",\"spinScope\":\"PROVINCE\",\"tripCondition\":{\"excludedProvinceCodes\":[\"11\"]}}").getAsJsonObject();
        var spin=service.spin(body,session);assertEquals("26",spin.get("provinceCode"));assertEquals("PINBALL",spin.get("style"));
        body.addProperty("gameType","ROULETTE");var payload=new com.google.gson.JsonObject();payload.addProperty("rouletteToken",spin.get("rouletteToken").toString());payload.addProperty("provinceCode","11");payload.addProperty("style","WHEEL");body.add("gamePayload",payload);
        var result=service.recommend(body,session);assertEquals("PINBALL",result.gameSummary().get("variant"));assertEquals("26",result.gameSummary().get("provinceCode"));assertEquals(1L,result.candidates().get(0).placeId());
        payload.addProperty("rouletteToken","forged");assertThrows(com.gogo.config.ApiException.class,()->service.recommend(body,session));
    }
    @Test void pinballRejectsUnknownStyleAndEmptyCandidates()throws Exception{
        var service=new RecommendationService(List.of(),null);
        for(String input:List.of("{\"style\":\"FAKE\"}","{\"style\":\"PINBALL\",\"spinScope\":\"PROVINCE\"}"))
            assertThrows(com.gogo.config.ApiException.class,()->service.spin(JsonParser.parseString(input).getAsJsonObject(),session()));
    }
    @Test void haeundaeTouchesSuyeongButNotTheFarSideOfBusan() {
        var board = DartBoard.get();
        double[] sample = board.sample("26350");
        assertEquals("26350", board.locatePlace(sample[0], sample[1], "26").getCode());
        Set<String> near = board.neighborhood("26350");
        assertTrue(near.contains("26350"));
        assertTrue(near.contains("26500"), "수영구");
        assertFalse(near.contains("26440"), "강서구");
        assertFalse(near.contains("11110"), "서울 종로구");
    }

    @Test void chosenProvinceSpinsItsDistrictsAndKeepsOnlyNeighbors() throws Exception {
        var board = DartBoard.get();
        List<Place> places = List.of(
            place(1, board.sample("26350"), "해운대"),
            place(2, board.sample("26500"), "수영"),
            place(3, board.sample("26440"), "강서"),
            place(11, board.sample("11110"), "종로")
        );
        var session = session();
        var service = new RecommendationService(places, null);
        var spinBody = JsonParser.parseString("{\"spinScope\":\"PROVINCE\",\"tripCondition\":{\"provinceCode\":\"26\"}}").getAsJsonObject();
        var spin = service.spin(spinBody, session);
        assertEquals("DISTRICT", spin.get("spinScope"));
        assertEquals("26", spin.get("provinceCode"));
        @SuppressWarnings("unchecked")
        List<RecommendationService.WheelSlice> slices = (List<RecommendationService.WheelSlice>) spin.get("candidateDistricts");
        assertEquals(List.of("26350", "26440", "26500"), slices.stream().map(RecommendationService.WheelSlice::code).toList());
        assertTrue(slices.stream().anyMatch(s -> s.code().equals(spin.get("districtCode"))));

        session.setAttribute("rouletteSpin", new RecommendationService.Spin(spin.get("rouletteToken").toString(), null, "26", "26350", System.currentTimeMillis() + 60_000));
        var recommend = JsonParser.parseString("{\"gameType\":\"ROULETTE\",\"tripCondition\":{\"provinceCode\":\"26\"},\"gamePayload\":{\"rouletteToken\":\"" + spin.get("rouletteToken") + "\"}}").getAsJsonObject();
        var result = service.recommend(recommend, session);
        assertEquals("해운대구", result.gameSummary().get("districtName"));
        assertEquals(List.of(1L, 2L), result.candidates().stream().map(RecommendationService.Candidate::placeId).toList());
        assertEquals("해운대구", result.candidates().get(0).regionName());
        assertTrue(result.candidates().stream().noneMatch(c -> c.placeId() == 3 || c.provinceCode().equals("11")));
    }

    @Test void busanjinDoesNotSkipDistrictsToReachGangseo() {
        var board = DartBoard.get();
        Set<String> near = board.neighborhood("26230");
        assertTrue(near.containsAll(Set.of("26230", "26170", "26260", "26290", "26320", "26470", "26530")));
        assertFalse(near.contains("26440"), "강서구까지 인접 지역으로 넓어지면 안 된다");
        assertFalse(board.neighborhood("26440").contains("26230"), "인접 관계는 양방향으로 같아야 한다");
    }

    @Test void winningDistrictIsFilledBeforeHigherScoringNeighbors() throws Exception {
        var board = DartBoard.get();
        String winner = "26230";
        String neighbor = "26470";
        assertTrue(board.neighborhood(winner).contains(neighbor));
        double[] home = board.sample(winner);
        double[] beside = board.sample(neighbor);
        assertEquals("부산진구", board.district(winner).orElseThrow().wheelName());
        List<Place> places = new ArrayList<>();
        places.add(place(1, home, "부산진", List.of("FOOD", "NATURE")));
        places.add(place(2, home, "부산진카페", List.of("CAFE")));
        for (int i = 0; i < 15; i++) places.add(place(100 + i, beside, "인접" + i, List.of("FOOD")));
        places.add(place(3, board.sample("26440"), "강서", List.of("FOOD")));
        var session = session();
        var service = new RecommendationService(places, null);
        session.setAttribute("rouletteSpin", new RecommendationService.Spin("ticket", null, "26", "26230", System.currentTimeMillis() + 60_000));
        var body = JsonParser.parseString("{\"gameType\":\"ROULETTE\",\"tripCondition\":{\"provinceCode\":\"26\",\"theme\":\"FOOD\"},\"sessionPreference\":{\"FOOD\":2},\"gamePayload\":{\"rouletteToken\":\"ticket\"}}").getAsJsonObject();
        var result = service.recommend(body, session);
        var ids = result.candidates().stream().map(RecommendationService.Candidate::placeId).toList();
        assertEquals(1L, ids.get(0));
        assertTrue(result.candidates().get(0).score() < result.candidates().get(1).score(),
            "취향 점수가 더 낮아도 당첨 지역을 먼저 추천해야 한다");
        assertEquals("부산진구", result.candidates().get(0).regionName());
        assertTrue(ids.stream().skip(1).allMatch(id -> id >= 100),
            () -> "Unexpected candidates: " + ids + "; neighbors: " + board.neighborhood(winner));
        assertEquals(12, ids.size());
        assertFalse(ids.contains(2L));
        assertFalse(ids.contains(3L));
    }

    @Test void nationwideSpinStillPicksAProvince() throws Exception {
        var board = DartBoard.get();
        List<Place> places = List.of(place(1, board.sample("26350"), "해운대"), place(11, board.sample("11110"), "종로"));
        var spin = new RecommendationService(places, null).spin(JsonParser.parseString("{\"spinScope\":\"PROVINCE\",\"tripCondition\":{}}").getAsJsonObject(), session());
        assertFalse(spin.containsKey("candidateDistricts"));
        assertTrue(Set.of("26", "11").contains(spin.get("provinceCode")));
    }

    static Place place(long id, double[] point, String name) { return place(id, point, name, List.of("NATURE")); }

    static Place place(long id, double[] point, String name, List<String> themes) {
        String province = name.equals("종로") ? "11" : "26";
        return new Place(id, id, name, province, province.equals("11") ? "서울" : "부산", name, "주소", point[0], point[1], "TEST", Long.toString(id), "V1", themes, "12", null, null);
    }

    static HttpSession session() {
        Map<String, Object> attributes = new HashMap<>();
        return (HttpSession) Proxy.newProxyInstance(HttpSession.class.getClassLoader(), new Class<?>[]{HttpSession.class}, (proxy, method, args) -> switch (method.getName()) {
            case "getAttribute" -> attributes.get(args[0]);
            case "setAttribute" -> { attributes.put((String) args[0], args[1]); yield null; }
            default -> null;
        });
    }
}
