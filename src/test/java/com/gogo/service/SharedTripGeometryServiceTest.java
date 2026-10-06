package com.gogo.service;

import com.google.gson.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static com.gogo.service.RouteGeometryService.*;

class SharedTripGeometryServiceTest {
    private JsonObject place(long id,int day,double lat,double lng){var p=new JsonObject();p.addProperty("placeId",id);p.addProperty("day",day);p.addProperty("latitude",lat);p.addProperty("longitude",lng);return p;}
    @Test void reusesRouterForDailyAndOvernightLegsButNotPendingPlaces(){
        var state=SharedTripService.initial();var stops=state.getAsJsonArray("stops");stops.add(place(3,2,35,129));stops.add(place(1,1,37,127));stops.add(place(2,1,37.001,127.001));stops.add(place(4,0,0,0));
        var road=new Path(.4,2,new double[][]{{37,127},{37.0005,127},{37.001,127.001}});var foot=new Path(.3,4,new double[][]{{37,127},{37.001,127.001}});
        var service=new SharedTripGeometryService(jobs->{assertEquals(2,jobs.get(Profile.ROAD).size());assertEquals(1,jobs.get(Profile.FOOT).size());var pair=jobs.get(Profile.ROAD).get(0);return Map.of(key(Profile.ROAD,pair[0],pair[1]),road,key(Profile.FOOT,pair[0],pair[1]),foot);});
        var result=service.paths(state,9);assertEquals(9,result.revision());assertEquals(2,result.legs().size());assertEquals(1,result.roadCount());assertEquals(1,result.footCount());
        var first=result.legs().get(0);assertEquals(1,first.fromPlaceId());assertEquals(2,first.toPlaceId());assertFalse(first.overnight());assertEquals(3,first.road().coords().length);assertEquals(foot,first.foot());
        var next=result.legs().get(1);assertEquals(2,next.day());assertTrue(next.overnight());assertNull(next.road());assertNull(next.foot());assertEquals(4,state.getAsJsonArray("stops").size());
        state.addProperty("closed",true);assertEquals(new Gson().toJson(result),new Gson().toJson(service.paths(state,9)));
    }
    @Test void unavailableRouterDoesNotInventRoadOrFootGeometry(){
        var state=SharedTripService.initial();state.getAsJsonArray("stops").add(place(1,1,37,127));state.getAsJsonArray("stops").add(place(2,1,37.001,127.001));var result=new SharedTripGeometryService(jobs->Map.of()).paths(state,1);assertNull(result.legs().get(0).road());assertNull(result.legs().get(0).foot());assertEquals(0,result.roadCount());
    }
}
