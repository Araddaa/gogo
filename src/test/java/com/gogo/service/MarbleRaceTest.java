package com.gogo.service;

import com.gogo.config.ApiException;
import com.gogo.model.Place;
import com.google.gson.*;
import jakarta.servlet.http.HttpSession;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.lang.reflect.Proxy;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MarbleRaceTest {
    final DartBoard board=DartBoard.get();
    RecommendationService service(){return new RecommendationService(List.of(
        DistrictRouletteTest.place(1,board.sample("26350"),"해운대",List.of("NATURE")),
        DistrictRouletteTest.place(2,board.sample("26500"),"수영",List.of("FOOD")),
        DistrictRouletteTest.place(3,board.sample("26440"),"강서",List.of("NATURE")),
        DistrictRouletteTest.place(11,board.sample("11110"),"종로",List.of("NATURE"))),null);}
    JsonObject body(String json){return JsonParser.parseString(json).getAsJsonObject();}
    @SuppressWarnings("unchecked") List<RecommendationService.WheelSlice> entrants(Map<String,Object> ticket){return (List<RecommendationService.WheelSlice>)ticket.get("entrants");}
    JsonObject result(Map<String,Object> ticket,String winner){
        JsonObject request=new JsonObject(),payload=new JsonObject();request.addProperty("gameType","ROULETTE");
        payload.addProperty("marbleToken",ticket.get("marbleToken").toString());payload.addProperty("winnerCode",winner);request.add("gamePayload",payload);return request;
    }
    @Test void automaticNationwideCandidatesRespectThemeAndAllExclusions()throws Exception{
        var service=service();var session=DistrictRouletteTest.session();
        var ticket=service.marbleRace(body("{\"tripCondition\":{\"theme\":\"NATURE\",\"excludedProvinceCodes\":[\"11\"],\"excludedRegionIds\":[3]}}"),session);
        assertEquals("PROVINCE",ticket.get("scope"));assertEquals(List.of("26"),entrants(ticket).stream().map(RecommendationService.WheelSlice::code).toList());
        var recommendation=service.recommend(result(ticket,"26"),session);
        assertEquals(List.of(1L),recommendation.candidates().stream().map(RecommendationService.Candidate::placeId).toList());
        assertEquals("MARBLE",recommendation.gameSummary().get("variant"));
    }
    @Test void provinceUsesOnlyEligibleDistrictsAndSnapshotCannotBeChangedByWinnerRequest()throws Exception{
        var service=service();var session=DistrictRouletteTest.session();
        var ticket=service.marbleRace(body("{\"tripCondition\":{\"provinceCode\":\"26\",\"theme\":\"NATURE\",\"periodCode\":\"TWO_NIGHTS\",\"budgetCode\":\"UNDER_200K\",\"transportCode\":\"CAR\"},\"sessionPreference\":{\"NATURE\":2}}"),session);
        assertEquals("DISTRICT",ticket.get("scope"));assertEquals(List.of("26350","26440"),entrants(ticket).stream().map(RecommendationService.WheelSlice::code).toList());
        var request=result(ticket,"26350");request.add("tripCondition",body("{\"provinceCode\":\"11\",\"theme\":\"FOOD\"}"));request.add("sessionPreference",body("{\"FOOD\":2}"));
        var recommendation=service.recommend(request,session);
        assertEquals("26",recommendation.tripCondition().get("provinceCode").getAsString());assertEquals("TWO_NIGHTS",recommendation.tripCondition().get("periodCode").getAsString());
        assertEquals("CAR",recommendation.tripCondition().get("transportCode").getAsString());assertEquals(2,recommendation.appliedPreference().get("NATURE"));
        assertEquals("26350",recommendation.gameSummary().get("districtCode"));assertEquals(1L,recommendation.candidates().get(0).placeId());
    }
    @Test void winnerMustBelongToSessionTicketAndCannotBeChangedButCanBeRetried()throws Exception{
        var service=service();var session=DistrictRouletteTest.session();var ticket=service.marbleRace(body("{}"),session);
        assertThrows(ApiException.class,()->service.recommend(result(ticket,"99"),session));
        assertThrows(ApiException.class,()->service.recommend(result(ticket,"26"),DistrictRouletteTest.session()));
        assertEquals("26",service.recommend(result(ticket,"26"),session).gameSummary().get("provinceCode"));
        assertEquals("26",service.recommend(result(ticket,"26"),session).gameSummary().get("provinceCode"));
        assertThrows(ApiException.class,()->service.recommend(result(ticket,"11"),session));
    }
    @Test void expiredAndReplacedTicketsAreRejected()throws Exception{
        var service=service();var session=DistrictRouletteTest.session();var ticket=service.marbleRace(body("{}"),session);
        var stored=(RecommendationService.MarbleTicket)session.getAttribute(RecommendationService.MARBLE_KEY);
        session.setAttribute(RecommendationService.MARBLE_KEY,new RecommendationService.MarbleTicket(stored.token(),stored.scope(),stored.entrants(),stored.context(),0,null));
        assertThrows(ApiException.class,()->service.recommend(result(ticket,"26"),session));
        service.marbleRace(body("{}"),session);assertThrows(ApiException.class,()->service.recommend(result(ticket,"26"),session));
    }
    @Test void emptyCandidatesAndInvalidConditionsFailWithoutFabricatedRegions()throws Exception{
        var service=service();
        for(String json:List.of("{\"tripCondition\":{\"theme\":\"SEA\"}}","{\"tripCondition\":{\"provinceCode\":\"26\",\"excludedProvinceCodes\":[\"26\"]}}","{\"tripCondition\":{\"theme\":\"FAKE\"}}"))
            assertThrows(ApiException.class,()->service.marbleRace(body(json),DistrictRouletteTest.session()));
    }
    @Test void lateCandidateRequestCannotReplaceNewerTravelConditions()throws Exception{
        var attributes=new ConcurrentHashMap<String,Object>();var entered=new CountDownLatch(1);var release=new CountDownLatch(1);var block=new AtomicBoolean(true);
        HttpSession session=(HttpSession)Proxy.newProxyInstance(HttpSession.class.getClassLoader(),new Class<?>[]{HttpSession.class},(proxy,method,args)->{
            if(method.getName().equals("getAttribute")){
                if(args[0].equals("sessionPreference")&&block.compareAndSet(true,false)){entered.countDown();assertTrue(release.await(5,TimeUnit.SECONDS));}
                return attributes.get(args[0]);
            }
            if(method.getName().equals("setAttribute")){if(args[1]==null)attributes.remove(args[0]);else attributes.put((String)args[0],args[1]);}
            return null;
        });
        var service=service();var executor=Executors.newSingleThreadExecutor();
        try{
            var old=executor.submit(()->service.marbleRace(body("{}"),session));assertTrue(entered.await(5,TimeUnit.SECONDS));
            var latest=service.marbleRace(body("{\"tripCondition\":{\"provinceCode\":\"26\"},\"sessionPreference\":{}}"),session);
            release.countDown();assertInstanceOf(ApiException.class,assertThrows(ExecutionException.class,()->old.get(5,TimeUnit.SECONDS)).getCause());
            assertEquals(latest.get("marbleToken"),((RecommendationService.MarbleTicket)session.getAttribute(RecommendationService.MARBLE_KEY)).token());
            assertEquals("26",((JsonObject)session.getAttribute("tripCondition")).get("provinceCode").getAsString());
        }finally{release.countDown();executor.shutdownNow();}
    }
}
