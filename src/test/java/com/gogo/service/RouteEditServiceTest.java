package com.gogo.service;
import com.gogo.config.ApiException;
import com.google.gson.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class RouteEditServiceTest {
    JsonObject source(){return JsonParser.parseString("""
        {"candidates":[{"placeId":1,"name":"A","latitude":35.16,"longitude":129.16},
        {"placeId":2,"name":"B","latitude":35.17,"longitude":129.17},
        {"placeId":3,"name":"C","latitude":35.18,"longitude":129.18}],
        "tripCondition":{"periodCode":"DAY_TRIP","transportCode":"CAR"}}
        """).getAsJsonObject();}
    @Test void manualOrderIsPreservedAndRemovedPlacesAreNotVisited(){
        var source=source();var edit=RouteEditService.apply(source,"3,1");
        var route=new RouteService(DartBoard.get()).plan(edit,null);
        assertEquals(List.of(3L,1L),route.getDays().get(0).getStops().stream().map(s->s.getPlaceId()).toList());
        assertEquals(3,source.getAsJsonArray("candidates").size());assertFalse(source.has("manualRouteOrder"));
    }
    @Test void onlyTrustedDistinctCandidateIdsAreAccepted(){
        for(String value:List.of("1,1","1,99","","1,","foo"))assertThrows(ApiException.class,()->RouteEditService.apply(source(),value));
    }
}
