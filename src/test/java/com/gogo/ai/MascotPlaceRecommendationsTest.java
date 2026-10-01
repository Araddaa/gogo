package com.gogo.ai;

import com.gogo.model.Place;
import com.google.gson.*;
import jakarta.servlet.http.HttpSession;
import java.util.*;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MascotPlaceRecommendationsTest {
    private static Place place(long id,String city,String province,String code,String name,String address,String category,String...themes){
        return new Place(id,code.equals("26")?1:2,city,code,province,name,address,35,129,"TEST",""+id,"V1",List.of(themes),category,null,null);
    }
    private static final List<Place> PLACES=List.of(
        place(1,"부산","부산","26","자갈치시장","부산 중구","38","FOOD","CITY"),
        place(2,"부산","부산","26","만화체험관","부산 중구","14","FOOD"),
        place(3,"부산","부산","26","분류미확인장소","부산 중구",null,"FOOD"),
        place(4,"부산","부산","26","부산식당","부산 해운대구","39","FOOD"),
        place(5,"부산","부산","26","부산국밥집","부산 사하구","39","FOOD"),
        place(6,"부산","부산","26","부산카페","부산 해운대구","39","CAFE"),
        place(7,"전북","전북","52","전주숲","전북특별자치도 전주시 완산구","12","NATURE"),
        place(8,"전북","전북","52","군산숲","전북특별자치도 군산시","12","NATURE"));
    static JsonObject plan(String region,String theme,String kind){
        var out=JsonParser.parseString("{\"action\":\"RECOMMEND\",\"query\":\"\",\"excludedThemes\":[],\"excludedRegions\":[],\"generationMode\":\"MODEL\",\"modelVersion\":\"gamgam-fixture\"}").getAsJsonObject();
        out.addProperty("region",region);out.addProperty("theme",theme);out.addProperty("kind",kind);return out;
    }
    static JsonObject selection(long...ids){
        var out=MascotSlmServiceTest.output("부산에서 먹을 곳을 골라봤어.");out.addProperty("generationMode","MODEL");
        var rows=new JsonArray();for(long id:ids){var row=new JsonObject();row.addProperty("id",id);row.addProperty("reason","요청한 지역 안에 있는 음식 테마의 식당이야.");rows.add(row);}out.add("selections",rows);return out;
    }
    private MascotPlaceRecommendations catalog(){return new MascotPlaceRecommendations(()->PLACES);}
    private MascotSlmService service(MascotSlmService.Gateway gateway){return new MascotSlmService(()->Map.of("GOGO_MASCOT_SLM_ENABLED","true"),gateway,catalog());}
    @Test void bothUnderstandingAndSelectionUseTheModelAndItsOrderIsPreserved(){
        HttpSession session=MascotSlmServiceTest.session(Map.of("user","PRIVATE_ACCOUNT"));var calls=new ArrayList<String>();long[] deadline={0};
        var service=service((e,input,d)->{
            assertFalse(Thread.holdsLock(session));assertFalse(input.toString().contains("PRIVATE"));String task=input.get("task").getAsString();calls.add(task);
            if(task.equals("understand")){deadline[0]=d;return plan("부산","FOOD","RESTAURANT");}
            assertEquals(deadline[0],d);var candidates=input.getAsJsonArray("candidates");assertEquals(2,candidates.size());
            assertTrue(candidates.asList().stream().allMatch(p->p.getAsJsonObject().get("restaurant").getAsBoolean()));return selection(5,4);
        });
        var result=service.answer(MascotSlmServiceTest.body("뭐 먹으러 갈까?"),session);
        assertEquals(List.of("understand","recommend"),calls);assertEquals("MODEL",result.generationMode());assertEquals(List.of(5L,4L),result.recommendations().stream().map(MascotSlmService.PlaceSuggestion::placeId).toList());assertEquals("부산국밥집",result.recommendations().get(0).name());
    }
    @Test void namedRestaurantRequestsDoNotInvokeOldKeywordTemplates(){
        for(String message:List.of("부산 음식점 추천해줘","부산 맛집 알려줘")){
            var service=service((e,input,d)->input.get("task").getAsString().equals("understand")?plan("부산","FOOD","RESTAURANT"):selection(4));
            var answer=service.answer(MascotSlmServiceTest.body(message),MascotSlmServiceTest.session(Map.of()));assertEquals("MODEL",answer.generationMode());assertNull(answer.fallbackReason());assertEquals("gamgam-fixture",answer.modelVersion());assertEquals(1,answer.recommendations().size());
        }
    }
    @Test void provincialRegionIdsCanBeNarrowedToVerifiedAddressCities()throws Exception{
        var prepared=catalog().prepare(plan("전주","NATURE","PLACE"),MascotSlmServiceTest.session(Map.of()));assertEquals(List.of(7L),prepared.candidates().stream().map(Place::placeId).toList());
        prepared=catalog().prepare(plan("부산 해운대구","FOOD","RESTAURANT"),MascotSlmServiceTest.session(Map.of()));assertEquals(List.of(4L),prepared.candidates().stream().map(Place::placeId).toList());
    }
    @Test void savedConditionsAndModelExclusionsIntersectWithoutChangingTheSession()throws Exception{
        var stored=new HashMap<String,Object>();stored.put("tripCondition",JsonParser.parseString("{\"provinceCode\":\"26\",\"excludedRegionIds\":[1]}").getAsJsonObject());var before=new HashMap<>(stored);
        var prepared=catalog().prepare(plan("전주","NATURE","PLACE"),MascotSlmServiceTest.session(stored));assertEquals("NO_MATCHING_PLACES",prepared.problem().fallbackReason());assertEquals(before,stored);
        var p=plan("부산","","PLACE");p.add("excludedThemes",JsonParser.parseString("[\"FOOD\"]"));prepared=catalog().prepare(p,MascotSlmServiceTest.session(Map.of()));assertEquals(List.of(6L),prepared.candidates().stream().map(Place::placeId).toList());
    }
    @Test void modelQueryIsUsedForDatabaseRetrieval()throws Exception{
        var p=plan("부산","FOOD","RESTAURANT");p.addProperty("query","국밥");assertEquals(5L,catalog().prepare(p,MascotSlmServiceTest.session(Map.of())).candidates().get(0).placeId());
    }
    @Test void unknownRegionsAndEmptyCandidatesDoNotInventRecommendations()throws Exception{
        assertEquals("PLACE_REGION_CLARIFICATION",catalog().prepare(plan("파리","FOOD","RESTAURANT"),MascotSlmServiceTest.session(Map.of())).problem().fallbackReason());
        var foodOnly=new MascotPlaceRecommendations(()->List.of(PLACES.get(0)));assertEquals("NO_MATCHING_PLACES",foodOnly.prepare(plan("부산","FOOD","RESTAURANT"),MascotSlmServiceTest.session(Map.of())).problem().fallbackReason());
    }
    @Test void unlistedDuplicateAndFractionalIdsAreRejected()throws Exception{
        var prepared=catalog().prepare(plan("부산","FOOD","RESTAURANT"),MascotSlmServiceTest.session(Map.of()));
        for(JsonObject invalid:List.of(selection(99),selection(4,4),selection(1))){assertThrows(IllegalArgumentException.class,()->catalog().complete(prepared,invalid,"gamgam-fixture"));}
        var fractional=selection(4);fractional.getAsJsonArray("selections").get(0).getAsJsonObject().addProperty("id",4.5);assertThrows(ArithmeticException.class,()->catalog().complete(prepared,fractional,"gamgam-fixture"));
    }
    @Test void unsupportedFactClaimsAndDifferentModelVersionsAreRejected()throws Exception{
        var prepared=catalog().prepare(plan("부산","FOOD","RESTAURANT"),MascotSlmServiceTest.session(Map.of()));var output=selection(4);
        output.getAsJsonArray("selections").get(0).getAsJsonObject().addProperty("reason","입장료는 무료고 1000원에 먹을 수 있어.");assertThrows(IllegalArgumentException.class,()->catalog().complete(prepared,output,"gamgam-fixture"));
        assertThrows(IllegalArgumentException.class,()->catalog().complete(prepared,selection(4),"other-model"));
    }
    @Test void secondStageFailureIsBasicGuidanceRatherThanFakeModelSuccess(){
        var service=service((e,input,d)->{if(input.get("task").getAsString().equals("understand"))return plan("부산","FOOD","RESTAURANT");throw new TimeoutException();});
        var answer=service.answer(MascotSlmServiceTest.body("부산 음식점 추천해줘"),MascotSlmServiceTest.session(Map.of()));assertEquals("RULES",answer.generationMode());assertEquals("none",answer.modelVersion());assertTrue(answer.recommendations().isEmpty());
    }
}
