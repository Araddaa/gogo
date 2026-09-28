package com.gogo;

import com.gogo.config.Json;
import com.gogo.service.NationalAreas;
import com.google.gson.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import java.net.*;
import java.net.http.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named="gogo.integration",matches="true")
class NationalIntegrationTest {
    final HttpClient client=HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).build();
    String csrf;
    JsonElement request(String path,Object body,int status) throws Exception {
        var builder=HttpRequest.newBuilder(URI.create("http://localhost:8080/gogo/api"+path)).timeout(java.time.Duration.ofSeconds(25));
        if(body!=null)builder.header("Content-Type","application/json").header("X-CSRF-Token",csrf).POST(HttpRequest.BodyPublishers.ofString(Json.GSON.toJson(body)));
        var response=client.send(builder.build(),HttpResponse.BodyHandlers.ofString());assertEquals(status,response.statusCode(),response.body());return JsonParser.parseString(response.body());
    }
    @Test void everyAreaIsReachableAndAllGamesHonorNationwideFilters() throws Exception {
        csrf=request("/session",null,200).getAsJsonObject().get("csrfToken").getAsString();
        var catalog=request("/catalog",null,200).getAsJsonObject();assertEquals(17,catalog.getAsJsonArray("provinces").size());assertTrue(catalog.get("placeCount").getAsInt()>650);
        for(var area:NationalAreas.ALL) {
            var result=request("/recommendations",Map.of("gameType","DART","gamePayload",Map.of("mode","PROVINCE","provinceCode",area.code()),"tripCondition",Map.of()),200).getAsJsonObject();
            var candidates=result.getAsJsonArray("candidates");assertFalse(candidates.isEmpty(),area.name());
            for(var candidate:candidates)assertEquals(area.code(),candidate.getAsJsonObject().get("provinceCode").getAsString());
        }
        var allCodes=NationalAreas.ALL.stream().map(NationalAreas.Area::code).toList();
        var exceptJeju=allCodes.stream().filter(code->!code.equals("50")).toList();
        var conditions=Map.of("excludedProvinceCodes",exceptJeju);
        var spin=request("/roulette",Map.of("spinScope","PROVINCE","tripCondition",conditions),200).getAsJsonObject();
        assertEquals("50",spin.get("provinceCode").getAsString());assertEquals(1,spin.getAsJsonArray("candidateProvinceCodes").size());
        var roulette=request("/recommendations",Map.of("gameType","ROULETTE","gamePayload",Map.of("rouletteToken",spin.get("rouletteToken").getAsString()),"tripCondition",conditions),200).getAsJsonObject();
        assertFalse(roulette.getAsJsonArray("candidates").isEmpty());
        for(var p:roulette.getAsJsonArray("candidates"))assertEquals("50",p.getAsJsonObject().get("provinceCode").getAsString());
        for(String game:List.of("TAROT","MBTI")) {
            Object payload=game.equals("TAROT")?Map.of("cardId","BLUE_REST"):Map.of("answers",Collections.nCopies(12,"B"));
            var result=request("/recommendations",Map.of("gameType",game,"gamePayload",payload,"tripCondition",Map.of("provinceCode","50")),200).getAsJsonObject();
            assertFalse(result.getAsJsonArray("candidates").isEmpty(),game);
            for(var p:result.getAsJsonArray("candidates"))assertEquals("50",p.getAsJsonObject().get("provinceCode").getAsString());
        }
        var empty=Map.of("excludedProvinceCodes",allCodes);
        request("/roulette",Map.of("spinScope","PROVINCE","tripCondition",empty),422);
        var result=request("/recommendations",Map.of("gameType","DART","gamePayload",Map.of("mode","PROVINCE","provinceCode","11"),"tripCondition",empty),200).getAsJsonObject();assertTrue(result.getAsJsonArray("candidates").isEmpty());
        request("/recommendations",Map.of("gameType","DART","gamePayload",Map.of("mode","PROVINCE","provinceCode","99")),400);
        request("/preferences",Map.of("preferences",Map.of(),"tripCondition",Map.of("provinceCode","50","excludedProvinceCodes",List.of("11","26"))),200);
        var restored=request("/session",null,200).getAsJsonObject().getAsJsonObject("tripCondition");assertEquals("50",restored.get("provinceCode").getAsString());assertEquals(2,restored.getAsJsonArray("excludedProvinceCodes").size());
    }
}