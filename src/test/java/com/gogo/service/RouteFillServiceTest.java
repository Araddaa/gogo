package com.gogo.service;

import com.gogo.config.ApiException;
import com.gogo.model.Place;
import com.google.gson.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class RouteFillServiceTest {
    JsonObject snapshot(){return JsonParser.parseString("""
        {"candidates":[{"placeId":1,"name":"선택 A","provinceCode":"26","provinceName":"부산","latitude":35.16,"longitude":129.16,"themes":["SEA"]},
                       {"placeId":2,"name":"선택 B","provinceCode":"26","provinceName":"부산","latitude":35.17,"longitude":129.17,"themes":["SEA"]}],
         "tripCondition":{"periodCode":"TWO_NIGHTS","transportCode":"CAR"}}
        """).getAsJsonObject();}
    Place place(long id,double lat,double lng,String province,String type){return new Place(id,1,"해운대구",province,"부산","추가 "+id,"",lat,lng,"KTO","id","v1",List.of("SEA"),type,null,null);}
    @Test void selectedModeDoesNotAddOrMutate(){
        var original=snapshot();var out=RouteFillService.prepare(original,"SELECTED_ONLY",List.of(place(3,35.18,129.18,"26","12")));
        assertEquals(2,out.getAsJsonArray("candidates").size());assertFalse(original.has("routeFillMode"));
    }
    @Test void autoOnlyAddsNearbySameProvinceAttractionsAndKeepsSelected(){
        var out=RouteFillService.prepare(snapshot(),"AUTO_FILL",List.of(place(1,35.16,129.16,"26","12"),place(3,35.18,129.18,"26","12"),
            place(4,37.5,127,"26","12"),place(5,35.18,129.18,"48","12"),place(6,35.18,129.18,"26","39"),place(7,35.18,129.18,"26","32")));
        assertEquals(3,out.getAsJsonArray("candidates").size());assertEquals(3,out.getAsJsonArray("routeAddedIds").get(0).getAsLong());
        var route=new RouteService(DartBoard.get()).plan(out,null);
        assertTrue(route.getNotes().stream().anyMatch(n->n.contains("주변 관광지 자동 추가: 추가 3")));
        assertEquals(Set.of(1L,2L,3L),new HashSet<>(route.getDays().stream().flatMap(d->d.getStops().stream()).map(s->s.getPlaceId()).toList()));
    }
    @Test void targetBoundedAndInvalidModeRejected(){
        var candidates=new ArrayList<Place>();for(int i=3;i<30;i++)candidates.add(place(i,35.18,129.18,"26","12"));
        assertEquals(12,RouteFillService.prepare(snapshot(),"AUTO_FILL",candidates).getAsJsonArray("candidates").size());
        assertThrows(ApiException.class,()->RouteFillService.mode("bad"));assertEquals("SELECTED_ONLY",RouteFillService.mode(null));
    }
    @Test void findsPlaceBetweenEndpointsEvenWhenNeitherEndpointIsWithin10km(){
        var input=snapshot();var selected=input.getAsJsonArray("candidates");
        selected.get(0).getAsJsonObject().addProperty("longitude",128.9);
        selected.get(1).getAsJsonObject().addProperty("longitude",129.4);
        var middle=place(3,35.165,129.15,"26","12");
        assertTrue(TravelRules.distanceKm(35.16,128.9,middle.latitude(),middle.longitude())>10);
        assertTrue(TravelRules.distanceKm(35.17,129.4,middle.latitude(),middle.longitude())>10);
        assertEquals(3,RouteFillService.prepare(input,"AUTO_FILL",List.of(middle)).getAsJsonArray("candidates").size());
    }
    @Test void segmentIsClampedAndDoesNotIncludeInfiniteExtension(){
        assertTrue(RouteFillService.segmentDistanceKm(35.16,129.15,35.16,128.9,35.16,129.4)<1);
        assertTrue(RouteFillService.segmentDistanceKm(35.16,129.7,35.16,128.9,35.16,129.4)>20);
        assertTrue(RouteFillService.segmentDistanceKm(35.5,129.15,35.16,128.9,35.16,129.4)>10);
        assertEquals(0,RouteFillService.segmentDistanceKm(35.16,129.16,35.16,129.16,35.16,129.16),1e-6);
    }
    @Test void fullDayDoesNotReplaceSelectedPlacesWithAutomaticCandidates(){
        var input=snapshot();input.getAsJsonObject("tripCondition").addProperty("periodCode","DAY_TRIP");
        var third=input.getAsJsonArray("candidates").get(1).deepCopy().getAsJsonObject();third.addProperty("placeId",8);
        input.getAsJsonArray("candidates").add(third);
        for(int i=9;i<=10;i++){var extra=third.deepCopy();extra.addProperty("placeId",i);input.getAsJsonArray("candidates").add(extra);}
        assertEquals(5,RouteFillService.prepare(input,"AUTO_FILL",List.of(place(3,35.18,129.18,"26","12"))).getAsJsonArray("candidates").size());
    }
    @Test void rejectsLongTransitDetourEvenInside10kmCorridor(){
        var input=snapshot();input.getAsJsonObject("tripCondition").addProperty("transportCode","PUBLIC");
        assertEquals(2,RouteFillService.prepare(input,"AUTO_FILL",List.of(place(3,35.24,129.16,"26","12"))).getAsJsonArray("candidates").size());
    }
    @Test void preferenceBreaksEqualDetourTieWhenOnlyOneSlotRemains(){
        var input=snapshot();input.getAsJsonObject("tripCondition").addProperty("periodCode","DAY_TRIP");
        input.add("appliedPreference",JsonParser.parseString("{\"NATURE\":2,\"SEA\":0}"));
        var sea=place(3,35.18,129.18,"26","12");
        var nature=new Place(4,1,"해운대구","26","부산","숲길","",35.18,129.18,"KTO","4","v1",List.of("NATURE"),"12",null,null);
        var out=RouteFillService.prepare(input,"AUTO_FILL",List.of(sea,nature));
        assertEquals(4,out.getAsJsonArray("routeAddedIds").get(0).getAsLong());
    }
}
