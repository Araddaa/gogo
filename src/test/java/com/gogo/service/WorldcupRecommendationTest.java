package com.gogo.service;

import com.gogo.model.Place;
import com.google.gson.JsonParser;
import jakarta.servlet.http.HttpSession;
import java.lang.reflect.Proxy;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WorldcupRecommendationTest {
    @Test void returnsSeparate32PlacePoolWithoutChangingNormalResultOrRegionFilter() throws Exception {
        List<Place> places = new ArrayList<>();
        for (int i=1;i<=45;i++) places.add(new Place(i,i<41?1:2,"구","26","부산","여행지 "+i,"주소",35.1,129.1,"TEST",""+i,"V1",List.of("NATURE"),"12",null,null));
        Map<String,Object> attributes = new HashMap<>();
        HttpSession session = (HttpSession) Proxy.newProxyInstance(HttpSession.class.getClassLoader(),new Class<?>[]{HttpSession.class},(proxy,method,args)->switch(method.getName()) {
            case "getAttribute" -> attributes.get(args[0]);
            case "setAttribute" -> {attributes.put((String)args[0],args[1]);yield null;}
            default -> null;
        });
        var body = JsonParser.parseString("{\"gameType\":\"DART\",\"tripCondition\":{\"excludedRegionIds\":[2]},\"gamePayload\":{\"mode\":\"PROVINCE\",\"provinceCode\":\"26\"}}").getAsJsonObject();
        var result = new RecommendationService(places,null).recommend(body,session);
        assertEquals(12,result.candidates().size());
        assertEquals(32,result.worldcupCandidates().size());
        assertEquals(result.candidates(),result.worldcupCandidates().subList(0,12));
        assertTrue(result.worldcupCandidates().stream().allMatch(p->p.regionId()==1));
        assertEquals(32,result.worldcupCandidates().stream().map(RecommendationService.Candidate::placeId).distinct().count());
        assertSame(result,attributes.get("lastRecommendation"));
        long winnerId=result.worldcupCandidates().get(31).placeId();
        var saved=RecommendationService.worldcupWinner(result,winnerId);
        assertEquals(1,saved.candidates().size());
        assertEquals(winnerId,saved.candidates().get(0).placeId());
        assertEquals(winnerId,saved.gameSummary().get("worldcupWinnerId"));
        assertEquals(result.resultToken(),saved.resultToken());
        assertEquals(12,result.candidates().size());
        assertFalse(result.gameSummary().containsKey("worldcupWinnerId"));
        assertThrows(com.gogo.config.ApiException.class,()->RecommendationService.worldcupWinner(result,9999));
        var single=RecommendationService.savedPlace(result,result.candidates().get(1).placeId());
        assertEquals(1,single.candidates().size());
        assertEquals(result.candidates().get(1),single.candidates().get(0));
        assertFalse(single.gameSummary().containsKey("worldcupWinnerId"));
    }
}
