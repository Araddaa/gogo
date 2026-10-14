package com.gogo.service;
import com.gogo.config.ApiException;
import com.google.gson.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RouteOriginTest {
    private final RouteService routes=new RouteService(DartBoard.get());
    JsonObject input(){return JsonParser.parseString("""
        {"candidates":[{"placeId":1,"name":"먼 곳","latitude":35.3,"longitude":129.2},
        {"placeId":2,"name":"가까운 곳","latitude":35.16,"longitude":129.16}],
        "tripCondition":{"periodCode":"DAY_TRIP","transportCode":"CAR"}}
        """).getAsJsonObject();}
    @Test void originDeterminesFirstStopAndAddsTravelTime(){
        var input=input();input.add("routeOrigin",new RouteOrigin("집",35.15,129.16,9*60,false).json());
        var route=routes.plan(input,null,(a,b,c,d,t)->new RouteService.Timing(5,30,"추정"));
        assertEquals(2,route.getStartPlaceId());assertEquals("09:00",route.getDays().get(0).getStart());
        assertEquals("09:30",route.getDays().get(0).getStops().get(0).getArrive());
        assertFalse(route.getDays().get(0).getStops().get(0).isOvernightLeg());
        assertEquals("1시간",route.getDays().get(0).getMoveText());
    }
    @Test void returnTripIsReportedAndCounted(){
        var input=input();input.add("routeOrigin",new RouteOrigin("집",35.15,129.16,9*60,true).json());
        var route=routes.plan(input,null);
        assertTrue(route.getNotes().stream().anyMatch(n->n.startsWith("귀가:")&&n.contains("도착 예상")));
        var outbound=routes.plan(withoutReturn(input),null);
        assertNotEquals(outbound.getMoveText(),route.getMoveText());
    }
    JsonObject withoutReturn(JsonObject input){var copy=input.deepCopy();copy.getAsJsonObject("routeOrigin").addProperty("returnHome",false);return copy;}
    @Test void invalidCoordinatesAndLateDepartureRejected(){
        var input=input();input.add("routeOrigin",new RouteOrigin("집",Double.NaN,129,540,false).json());
        assertThrows(ApiException.class,()->routes.plan(input,null));
        input.add("routeOrigin",new RouteOrigin("집",35.15,129.16,1080,false).json());
        assertThrows(ApiException.class,()->routes.plan(input,null));
    }
    @Test void impossibleOriginLegDoesNotProduceAnEmptyMap(){
        var input=input();input.add("routeOrigin",new RouteOrigin("집",35.15,129.16,17*60,false).json());
        var route=routes.plan(input,null,(a,b,c,d,t)->new RouteService.Timing(1,60,"추정"));
        assertTrue(route.getDays().get(0).isTravelOnly());assertEquals("18:00",route.getDays().get(0).getEnd());
    }
    @Test void ulsanToSeoulUsesEnteredSixHoursRatherThanLocalTransitSpeed(){
        var input=input();input.getAsJsonObject("tripCondition").addProperty("periodCode","ONE_NIGHT");
        input.getAsJsonArray("candidates").get(0).getAsJsonObject().addProperty("latitude",37.56);
        input.getAsJsonArray("candidates").get(0).getAsJsonObject().addProperty("longitude",126.97);
        input.getAsJsonArray("candidates").remove(1);
        input.add("routeOrigin",new RouteOrigin("울산 집",35.53,129.31,9*60,false,360,false).json());
        var route=routes.plan(input,null);assertEquals("15:00",route.getDays().get(0).getStops().get(0).getArrive());
        input.add("routeOrigin",new RouteOrigin("울산 집",35.53,129.31,9*60,true,360,false).json());
        route=routes.plan(input,null);assertEquals(1,route.getStopCount());assertEquals(2,route.getDays().size());assertTrue(route.getDays().get(1).isTravelOnly());
        input.add("routeOrigin",new RouteOrigin("울산 집",35.53,129.31,9*60,false,600,false).json());
        route=routes.plan(input,null);assertEquals(2,route.getDays().size());assertTrue(route.getDays().get(0).isTravelOnly());
        assertEquals("19:00",route.getDays().get(0).getEnd());assertEquals("10:00",route.getDays().get(1).getStops().get(0).getArrive());
    }
    @Test void longReturnDoesNotDeleteBothSeoulPlacesAfterArrivalDay(){
        var input=input();input.getAsJsonObject("tripCondition").addProperty("periodCode","ONE_NIGHT");
        for(var place:input.getAsJsonArray("candidates")){place.getAsJsonObject().addProperty("latitude",37.55);place.getAsJsonObject().addProperty("longitude",126.97);}
        input.add("routeOrigin",new RouteOrigin("출발지",35.53,129.31,540,true).json());
        var route=routes.plan(input,null,(a,b,c,d,t)->new RouteService.Timing(358,Math.abs(a-35.53)<.001?870:10,"대중교통 추정"));
        assertTrue(route.getDays().get(0).isTravelOnly());assertEquals("23:30",route.getDays().get(0).getEnd());
        assertEquals(2,route.getStopCount());assertTrue(route.getUnused().isEmpty());
        assertTrue(route.getNotes().stream().anyMatch(n->n.startsWith("귀가:")&&n.contains("18시를 넘")));
    }
    @Test void arrivalDayWithHotelGoesToHotelAndLeavesFromItNextMorning(){
        var input=input();input.getAsJsonObject("tripCondition").addProperty("periodCode","ONE_NIGHT");
        input.add("routeOrigin",new RouteOrigin("집",35.53,129.31,540,false,600,true).json());
        input.add("routeLodgings",JsonParser.parseString("{\"1\":{\"name\":\"첫날 숙소\",\"lat\":35.2,\"lng\":129.1}}"));
        var route=routes.plan(input,null,(a,b,c,d,t)->new RouteService.Timing(2,10,"도로 실측"));
        var first=route.getDays().get(0);assertTrue(first.isTravelOnly());assertNotNull(first.getLodging());
        assertEquals("19:00",first.getLodging().getArrive());
        var second=route.getDays().get(1);assertEquals("첫날 숙소",second.getMorningFrom());
        assertTrue(second.getOvernightUrl().contains(",35.200000,129.100000/"));
        assertEquals(2,route.getStopCount());
    }
}
