package com.gogo.service;

import com.gogo.config.ApiException;
import com.google.gson.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.gogo.service.RouteGeometryService.*;

class SharedTripLodgingTest {
    private JsonObject json(String text){return JsonParser.parseString(text).getAsJsonObject();}
    private JsonObject lodging(){return json("{\"contentId\":\"hotel1\",\"name\":\"숙소\",\"latitude\":37.001,\"longitude\":127.001}");}
    @Test void trustedSelectionReplacementRemovalAndPeriodPruning(){
        var state=SharedTripService.initial();var op=json("{\"action\":\"LODGING\",\"night\":1,\"contentId\":\"hotel1\",\"name\":\"forged\"}");
        var selected=SharedTripService.apply(state,op,lodging(),1);
        assertFalse(state.has("lodgings"));assertEquals("숙소",selected.getAsJsonObject("lodgings").getAsJsonObject("1").get("name").getAsString());
        assertThrows(ApiException.class,()->SharedTripService.apply(state,op,null,1));
        assertThrows(ApiException.class,()->SharedTripService.apply(state,json("{\"action\":\"LODGING\",\"night\":2,\"contentId\":\"hotel1\"}"),lodging(),1));
        var removed=SharedTripService.apply(selected,json("{\"action\":\"CLEAR_LODGING\",\"night\":1}"),null,1);assertEquals(0,removed.getAsJsonObject("lodgings").size());
        var shorter=SharedTripService.apply(selected,json("{\"action\":\"SETTINGS\",\"title\":\"여행\",\"dayCount\":2,\"nightCount\":0}"),null,1);assertEquals(0,shorter.getAsJsonObject("lodgings").size());
        selected.addProperty("closed",true);assertThrows(ApiException.class,()->SharedTripService.apply(selected,op,lodging(),1));
    }
    @Test void geometryConnectsHotelBetweenDaysAndPreservesReadOnlyResults(){
        var s=SharedTripService.initial();s.getAsJsonArray("stops").add(json("{\"placeId\":1,\"day\":1,\"latitude\":37,\"longitude\":127}"));s.getAsJsonArray("stops").add(json("{\"placeId\":2,\"day\":2,\"latitude\":37.002,\"longitude\":127.002}"));
        var hotels=new JsonObject();hotels.add("1",lodging());s.add("lodgings",hotels);
        var service=new SharedTripGeometryService(jobs->{assertEquals(2,jobs.get(Profile.ROAD).size());return Map.of();});
        var result=service.paths(s,4);assertEquals(2,result.legs().size());assertEquals(-1,result.legs().get(0).toPlaceId());assertFalse(result.legs().get(0).overnight());assertEquals(-1,result.legs().get(1).fromPlaceId());assertTrue(result.legs().get(1).overnight());
        s.addProperty("closed",true);assertEquals(new Gson().toJson(result),new Gson().toJson(service.paths(s,4)));
    }
    @Test void optimizationKeepsHotelAndCountsHotelTransfersInDailyLoad(){
        var places=List.of(json("{\"placeId\":1,\"latitude\":37,\"longitude\":127}"),json("{\"placeId\":2,\"latitude\":37.002,\"longitude\":127.002}"));
        var hotels=new JsonObject();hotels.add("1",json("{\"latitude\":35,\"longitude\":129}"));
        var plain=SharedTripOrderService.plan(places,2);var withHotel=SharedTripOrderService.plan(places,2,hotels);
        assertEquals(2,withHotel.stops().size());assertTrue(withHotel.busiestMinutes()>plain.busiestMinutes());assertEquals(1,hotels.size());
    }
}
