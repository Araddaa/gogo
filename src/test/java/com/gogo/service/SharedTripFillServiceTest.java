package com.gogo.service;
import com.gogo.config.ApiException;
import com.gogo.model.Place;
import com.google.gson.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class SharedTripFillServiceTest {
    private Place place(long id,double lat,double lng,String province,String type){
        return new Place(id,1,"서울",province,"서울","장소"+id,"주소",lat,lng,"TOUR_API",""+id,"v1",List.of("NATURE"),type,"photo.jpg",null);
    }
    private JsonObject state(){
        var state=SharedTripService.initial();state.addProperty("dayCount",1);
        var stop=RoutePlaceService.candidate(place(1,37.5,127,"11","12"));stop.addProperty("day",0);
        state.getAsJsonArray("stops").add(stop);return state;
    }
    @Test void fillsNearbyAndPreservesOriginalsWithoutMutatingState(){
        var input=state();var before=input.deepCopy();
        var result=SharedTripFillService.fill(input,List.of(place(2,37.501,127.001,"11","12"),place(3,35.5,129,"11","12"),place(4,37.502,127,"26","12"),place(5,37.501,127,"11","32"),place(6,37.501,127,"11","39")));
        assertEquals(before,input);assertEquals(2,result.getAsJsonArray("stops").size());
        assertEquals(Set.of(1L,2L),ids(result));
        assertTrue(result.getAsJsonArray("stops").asList().stream().anyMatch(p->p.getAsJsonObject().has("autoAdded")));
        var applied=SharedTripService.apply(input,JsonParser.parseString("{\"action\":\"AUTO_FILL\"}").getAsJsonObject(),result);
        assertEquals(result.get("stops"),applied.get("stops"));
        assertThrows(ApiException.class,()->SharedTripService.apply(input,JsonParser.parseString("{\"action\":\"AUTO_FILL\",\"stops\":[]}").getAsJsonObject(),null));
    }
    @Test void respectsVotesAndDoesNotDuplicateWhenRepeated(){
        var input=state();input.add("polls",JsonParser.parseString("[{\"placeId\":2,\"decision\":\"PENDING\"},{\"placeId\":3,\"decision\":\"HELD\"}]"));
        var catalog=List.of(place(1,37.5,127,"11","12"),place(2,37.501,127,"11","12"),place(3,37.502,127,"11","12"),place(4,37.503,127,"11","12"));
        var result=SharedTripFillService.fill(input,catalog);assertEquals(Set.of(1L,4L),ids(result));
        input.add("stops",result.get("stops"));assertEquals(ids(result),ids(SharedTripFillService.fill(input,catalog)));
    }
    @Test void overfullDaysNeverGetMorePlacesAndHotelsArePreserved(){
        var input=state();
        for(int i=2;i<=6;i++){var point=RoutePlaceService.candidate(place(i,37.5+i*.001,127,"11","12"));point.addProperty("day",1);input.getAsJsonArray("stops").add(point);}
        assertEquals(6,SharedTripFillService.fill(input,List.of(place(7,37.51,127,"11","12"))).getAsJsonArray("stops").size());
        input=state();input.addProperty("dayCount",2);input.add("lodgings",JsonParser.parseString("{\"1\":{\"name\":\"숙소\",\"latitude\":37.51,\"longitude\":127.01}}"));
        var op=JsonParser.parseString("{\"action\":\"AUTO_FILL\"}").getAsJsonObject();
        var applied=SharedTripService.apply(input,op,SharedTripFillService.fill(input,List.of(place(7,37.51,127,"11","12"))));
        assertEquals(input.get("lodgings"),applied.get("lodgings"));assertTrue(ids(applied).contains(1L));
    }
    @Test void emptyAndClosedRoomsAreRejected(){
        assertThrows(ApiException.class,()->SharedTripFillService.fill(SharedTripService.initial(),List.of()));
        var input=state();input.addProperty("closed",true);assertThrows(ApiException.class,()->SharedTripFillService.fill(input,List.of()));
    }
    @Test void hotelLegIsPartOfCorridorEvenWithOnlyOneSelectedPlace(){
        var input=state();input.addProperty("dayCount",2);
        input.add("lodgings",JsonParser.parseString("{\"1\":{\"latitude\":37.5,\"longitude\":127.3}}"));
        var hotelNeighbor=place(9,37.5,127.29,"11","12");
        assertTrue(TravelRules.distanceKm(37.5,127,hotelNeighbor.latitude(),hotelNeighbor.longitude())>10);
        assertTrue(ids(SharedTripFillService.fill(input,List.of(hotelNeighbor))).contains(9L));
    }
    private Set<Long> ids(JsonObject state){var ids=new HashSet<Long>();for(var item:state.getAsJsonArray("stops"))ids.add(item.getAsJsonObject().get("placeId").getAsLong());return ids;}
}
