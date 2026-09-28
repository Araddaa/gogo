package com.gogo.service;

import com.gogo.config.ApiException;
import com.gogo.config.Json;
import com.google.gson.*;
import org.junit.jupiter.api.Test;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class NationalAreasTest {
    @Test void bundledRealDataCoversAllTravelAreasWithUniqueSourcesAndValidTags() throws Exception {
        Set<String> codes=new HashSet<>(), sources=new HashSet<>();
        try(var input=getClass().getResourceAsStream("/db/national-places.json")) {
            var data=JsonParser.parseReader(new InputStreamReader(input,StandardCharsets.UTF_8)).getAsJsonObject();
            var places=data.getAsJsonArray("places");assertTrue(places.size()>650);
            for(var value:places) {
                var p=value.getAsJsonObject();String code=p.get("provinceCode").getAsString();codes.add(code);
                assertTrue(NationalAreas.contains(code));
                assertTrue(NationalAreas.validCoordinates(p.get("latitude").getAsDouble(),p.get("longitude").getAsDouble()));
                assertTrue(sources.add(p.get("sourceCode").getAsString()+":"+p.get("externalId").getAsString()));
                assertFalse(p.get("address").getAsString().isBlank());
                var themes=p.getAsJsonArray("themes");assertTrue(themes.size()>=1&&themes.size()<=3);
                for(var t:themes)assertTrue(TravelRules.THEMES.contains(t.getAsString()));
            }
        }
        assertEquals(new HashSet<>(NationalAreas.ALL.stream().map(NationalAreas.Area::code).toList()),codes);
        assertEquals(17,codes.size());
    }
    @Test void filtersAllowAllSeventeenExclusionsAndRejectUnknownRegions() {
        var condition=new JsonObject();condition.add("excludedProvinceCodes",Json.GSON.toJsonTree(NationalAreas.ALL.stream().map(NationalAreas.Area::code).toList()));
        assertEquals(17,TravelRules.tripCondition(condition).getAsJsonArray("excludedProvinceCodes").size());
        condition.addProperty("provinceCode","99");assertThrows(ApiException.class,()->TravelRules.tripCondition(condition));
        condition.addProperty("provinceCode","50");assertEquals("50",TravelRules.tripCondition(condition).get("provinceCode").getAsString());
        condition.add("excludedProvinceCodes",JsonParser.parseString("[11]"));assertThrows(ApiException.class,()->TravelRules.tripCondition(condition));
    }
    @Test void nationalBoundsIncludeJejuAndNorthernGangwonButRejectForeignAndNonfinitePoints() {
        assertTrue(NationalAreas.validCoordinates(33.24,126.56));assertTrue(NationalAreas.validCoordinates(38.5,128.4));
        assertFalse(NationalAreas.validCoordinates(Double.NaN,127));assertFalse(NationalAreas.validCoordinates(35,Double.POSITIVE_INFINITY));
        assertFalse(NationalAreas.validCoordinates(37,139));assertFalse(NationalAreas.validCoordinates(30,127));
        assertEquals("강원",NationalAreas.name("42"));assertEquals("전북",NationalAreas.name("45"));
    }
}