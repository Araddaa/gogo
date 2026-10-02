package com.gogo.ai;

import com.gogo.config.*;
import com.gogo.model.*;
import com.gogo.service.*;
import com.google.gson.*;
import jakarta.servlet.http.HttpSession;
import java.lang.reflect.Proxy;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TarotSlmServiceTest {
    static final Map<String,String> ENABLED=Map.of("GOGO_SLM_ENABLED","true","GOGO_SLM_MODEL","fixture-v1");
    static TarotReading reading(){
        int[] order=new int[78];for(int i=0;i<78;i++)order[i]=i;
        TarotReading reading=new TarotReading(order);
        for(int i=0;i<3;i++){reading.place(i,i);reading.reveal(i);}
        return reading;
    }
    static Place place(long id,long region,String name,String province,String area,List<String> themes){
        return new Place(id,region,area,province,NationalAreas.name(province),name,"검증된 주소 "+id,35.1,129.1,"TEST","external-"+id,"TAG-TEST",themes,"12",null,null);
    }
    static List<Place> places(){return List.of(place(1,10,"숲 길","26","해운대구",List.of("NATURE")),place(2,10,"쉼터","26","해운대구",List.of("RELAX")),place(3,10,"산책길","26","해운대구",List.of("NATURE","RELAX")),place(4,20,"다른 도시","11","종로구",List.of("NATURE")));}
    static JsonObject proposal(JsonObject input){
        JsonObject out=new JsonObject();JsonArray rows=new JsonArray();
        for(JsonElement value:input.getAsJsonArray("cards")){
            JsonObject card=value.getAsJsonObject(),row=new JsonObject();
            for(String key:List.of("cardId","position","reversed"))row.add(key,card.get(key));
            row.addProperty("text",card.get("meaning").getAsString());rows.add(row);
        }
        out.add("cardReadings",rows);out.addProperty("overallReading","새로운 풍경을 만나고 조용히 쉬어가는 여행을 제안해요.");
        out.add("themes",JsonParser.parseString("[\"NATURE\",\"RELAX\"]"));
        out.add("region",JsonParser.parseString("{\"provinceName\":\"부산\",\"regionName\":\"해운대구\"}"));
        out.add("places",JsonParser.parseString("[{\"name\":\"숲길\"},{\"name\":\"쉼터\"},{\"name\":\"산책길\"}]"));return out;
    }
    static JsonObject reasons(){return JsonParser.parseString("{\"reasons\":[{\"placeId\":1,\"cardId\":\"M00\",\"theme\":\"NATURE\"},{\"placeId\":2,\"cardId\":\"M02\",\"theme\":\"RELAX\"},{\"placeId\":3,\"cardId\":\"M00\",\"theme\":\"NATURE\"}]}").getAsJsonObject();}
    static TarotSlmService service(TarotSlmClient.Gateway gateway){return new TarotSlmService(()->ENABLED,gateway);}
    static TarotSlmService.Outcome run(TarotSlmService service,List<Place> places){return service.propose(TarotSlmService.snapshot(reading()),new JsonObject(),Map.of(),places,List.of("ACTIVITY","CULTURE"),null);}

    @Test void validatesNamesAndGroundsReasonsWithoutModelAddresses(){
        var out=run(service((system,input,deadline)->system.equals(TarotSlmPrompts.PROPOSE)?proposal(input):reasons()),places());
        assertEquals(List.of(1L,2L,3L),out.primaryPlaceIds());assertEquals(10L,out.regionId());
        assertEquals("MODEL",out.metadata().get("generationMode"));assertEquals(false,out.metadata().get("fallback"));
        assertEquals(3,out.reasons().size());assertTrue(out.reasons().get(1L).contains("바보"));
    }
    @Test void rejectsUnknownAndAmbiguousNamesButKeepsVerifiedRegionForSupplements(){
        var all=new ArrayList<>(places());all.add(place(5,10,"숲길","26","해운대구",List.of("CULTURE")));
        var out=run(service((s,i,d)->{if(s.equals(TarotSlmPrompts.REASONS))return reasons();var p=proposal(i);p.getAsJsonArray("places").get(1).getAsJsonObject().addProperty("name","존재하지않는장소");return p;}),all);
        assertEquals(List.of(3L),out.primaryPlaceIds());assertEquals(1,out.metadata().get("resolvedCount"));assertEquals("MIXED",out.metadata().get("generationMode"));
    }
    @Test void excludedOrSelectedRegionCannotBeOverridden(){
        var out=run(service((s,i,d)->proposal(i)),List.of(places().get(3)));
        assertNull(out.regionId());assertEquals("INVALID_REGION",out.metadata().get("fallbackReason"));assertTrue(out.primaryPlaceIds().isEmpty());
        out=service((s,i,d)->proposal(i)).propose(TarotSlmService.snapshot(reading()),new JsonObject(),Map.of(),places(),List.of("CULTURE"),20L);
        assertEquals(20L,out.regionId());assertEquals("INVALID_REGION",out.metadata().get("fallbackReason"));
    }
    @Test void changedCardDirectionAndUnsupportedFactsAreRejected(){
        for(String mutation:List.of("direction","text","theme")){
            var out=run(service((s,i,d)->{var p=proposal(i);switch(mutation){
                case "direction"->p.getAsJsonArray("cardReadings").get(0).getAsJsonObject().addProperty("reversed",true);
                case "text"->p.addProperty("overallReading","입장료는 무료예요.");
                case "theme"->p.add("themes",JsonParser.parseString("[\"INVALID\",\"RELAX\"]"));
            }return p;}),places());assertEquals("RULES",out.metadata().get("generationMode"));
        }
    }
    @Test void ungroundedReasonCodesDoNotBecomeProse(){
        var invalid=JsonParser.parseString("{\"reasons\":[{\"placeId\":999,\"cardId\":\"M00\",\"theme\":\"NATURE\"},{\"placeId\":1,\"cardId\":\"M01\",\"theme\":\"NATURE\"}]}").getAsJsonObject();
        assertTrue(TarotSlmService.groundedReasons(invalid,places(),TarotSlmService.snapshot(reading())).isEmpty());
    }
    @Test void disabledAndEmptyDoNotCallModelAndFailuresReturnRules(){
        var disabled=new TarotSlmService(()->Map.of(),(s,i,d)->{throw new AssertionError();});assertEquals("DISABLED",run(disabled,places()).metadata().get("fallbackReason"));
        assertEquals("NO_CANDIDATES",run(service((s,i,d)->{throw new AssertionError();}),List.of()).metadata().get("fallbackReason"));
        assertEquals("TIMEOUT",run(service((s,i,d)->{throw new TimeoutException();}),places()).metadata().get("fallbackReason"));
    }
    @Test void concurrentInferenceFallsBackImmediatelyAndPermitIsReleased()throws Exception{
        CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
        var slow=service((s,i,d)->{entered.countDown();release.await(2,TimeUnit.SECONDS);throw new TimeoutException();});
        ExecutorService executor=Executors.newSingleThreadExecutor();
        try{var future=executor.submit(()->run(slow,places()));assertTrue(entered.await(2,TimeUnit.SECONDS));
            assertEquals("BUSY",run(service((s,i,d)->{throw new AssertionError();}),places()).metadata().get("fallbackReason"));
            release.countDown();future.get(3,TimeUnit.SECONDS);assertEquals("TIMEOUT",run(service((s,i,d)->{throw new TimeoutException();}),places()).metadata().get("fallbackReason"));
        }finally{release.countDown();executor.shutdownNow();}
    }
    static HttpSession session(Map<String,Object> stored){return (HttpSession)Proxy.newProxyInstance(HttpSession.class.getClassLoader(),new Class<?>[]{HttpSession.class},(proxy,method,args)->switch(method.getName()){
        case "getAttribute"->stored.get(args[0]);case "setAttribute"->{stored.put((String)args[0],args[1]);yield null;}case "removeAttribute"->{stored.remove(args[0]);yield null;}default->null;
    });}
    @Test void recommendationPipelinePreservesDbFactsSnapshotsAndRegionalSupplements()throws Exception{
        var rows=new ArrayList<>(places());rows.add(place(5,10,"추가풍경","26","해운대구",List.of("NATURE")));
        var engine=new RecommendationService(rows,service((s,i,d)->{assertFalse(Thread.holdsLock(activeSession.get()));return s.equals(TarotSlmPrompts.PROPOSE)?proposal(i):reasons();}));
        var reading=reading();Map<String,Object> stored=new HashMap<>();stored.put(TarotReading.SESSION_KEY,reading);HttpSession session=session(stored);activeSession.set(session);
        try{var result=engine.recommend(TarotGame.recommendationBody(reading,new JsonObject()),session);
            assertEquals(List.of(1L,2L,3L,5L),result.candidates().stream().map(RecommendationService.Candidate::placeId).toList());
            assertEquals("검증된 주소 1",result.candidates().get(0).address());assertSame(result,stored.get("lastRecommendation"));
            var restored=Json.GSON.fromJson(Json.GSON.toJson(result),RecommendationService.Result.class);
            assertEquals(result.candidates(),restored.candidates());assertNotNull(restored.gameSummary().get("slm"));
        }finally{activeSession.remove();}
    }
    private static final ThreadLocal<HttpSession> activeSession=new ThreadLocal<>();
    @Test void selectedProvinceAndExclusionsApplyBeforeModelAndStaleReadingIsNotPublished()throws Exception{
        Map<String,Object> stored=new HashMap<>();var reading=reading();stored.put(TarotReading.SESSION_KEY,reading);HttpSession session=session(stored);
        var engine=new RecommendationService(places(),service((s,i,d)->{assertEquals(1,i.getAsJsonArray("allowedRegions").size());assertEquals("서울",i.getAsJsonArray("allowedRegions").get(0).getAsJsonObject().get("provinceName").getAsString());return proposal(i);}));
        var condition=JsonParser.parseString("{\"provinceCode\":\"11\",\"excludedRegionIds\":[10]}").getAsJsonObject();
        var result=engine.recommend(TarotGame.recommendationBody(reading,condition),session);
        assertTrue(result.candidates().stream().allMatch(c->c.provinceCode().equals("11")));
        var stale=new RecommendationService(places(),service((s,i,d)->{stored.put(TarotReading.SESSION_KEY,reading());throw new TimeoutException();}));
        assertThrows(ApiException.class,()->stale.recommend(TarotGame.recommendationBody(reading,new JsonObject()),session));assertSame(result,stored.get("lastRecommendation"));
    }
}
