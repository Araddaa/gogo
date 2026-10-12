package com.gogo.ai;

import com.gogo.model.Place;
import com.google.gson.*;
import jakarta.servlet.http.HttpSession;
import java.util.*;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MascotPlaceRecommendationsTest {
    @Test void petCompanionIsRetainedButVenuePermissionIsNotClaimed()throws Exception{
        var prepared=catalog().prepare(plan("부산","FOOD","RESTAURANT"),MascotSlmServiceTest.session(Map.of()));
        var state=JsonParser.parseString("{\"반려동물\":\"강아지\"}").getAsJsonObject();
        var answer=catalog().complete(prepared,selection(4),"gamgam-fixture","그 조건으로 추천해줘",state);
        assertTrue(answer.reply().contains("반려동물 동반 허용 여부는 DB에서 확인하지 못했어")||answer.reply().contains("반려동물 동반 허용 여부는 DB에서 확인하지 못했으니"));
        assertTrue(answer.postprocessing().contains("pets-unverified"));
        assertFalse(catalog().complete(prepared,selection(4),"gamgam-fixture","그 조건으로 추천해줘",new JsonObject()).postprocessing().contains("pets-unverified"));
    }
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
    @Test void specificPlaceTypesCannotBeFilledWithBroadThemeMatches()throws Exception{
        var helper=new MascotPlaceRecommendations(()->List.of(
            place(10,"제주","제주","50","제주박물관","제주시","14","CULTURE"),
            place(11,"제주","제주","50","제주성터","제주시","12","CULTURE")));
        var p=plan("제주","CULTURE","PLACE");p.addProperty("query","박물관");
        assertEquals(List.of(10L),helper.prepare(p,MascotSlmServiceTest.session(Map.of())).candidates().stream().map(Place::placeId).toList());
        p.addProperty("query","미술관");
        assertEquals("NO_MATCHING_PLACES",helper.prepare(p,MascotSlmServiceTest.session(Map.of())).problem().fallbackReason());
    }
    @Test void aNewSearchForOnePlaceIsNotLimitedToThePreviousList()throws Exception{
        // Region-change regression: "이번에는 서울로 바꿀게. 서울 박물관 한 곳만" failed inside the old Jeju list.
        var session=MascotSlmServiceTest.session(Map.of("mascotLastPlaces",List.of(5L)));var p=plan("부산","FOOD","RESTAURANT");
        var fresh=catalog().prepare(p,session,"이번에는 바꿀게. 부산 음식점 한 곳만 추천해줘");
        assertTrue(fresh.candidates().stream().anyMatch(place->place.placeId()==4L));assertEquals(1,fresh.maxSelections());
        assertEquals(List.of(5L),catalog().prepare(p,session,"아까 추천한 곳 중 한 곳만 골라줘").candidates().stream().map(Place::placeId).toList());
    }
    @Test void stairFreeRequestsSayAccessibilityWasNotChecked()throws Exception{
        var prepared=catalog().prepare(plan("부산","FOOD","RESTAURANT"),MascotSlmServiceTest.session(Map.of()),"부모님이 계단을 못 올라가. 부산 음식점 추천해줘");
        var answer=catalog().complete(prepared,selection(4),"gamgam-fixture","부모님이 계단을 못 올라가. 부산 음식점 추천해줘");
        assertTrue(answer.reply().contains("확인하지 못했어"),answer.reply());assertTrue(answer.postprocessing().contains("accessibility-unverified"));
        assertFalse(catalog().complete(prepared,selection(4),"gamgam-fixture","부산 음식점 추천해줘").reply().contains("확인하지 못했어"));
    }
    @Test void unsupportedAccessibilityReasonsAreReplacedWithCatalogFacts()throws Exception{
        var prepared=catalog().prepare(plan("부산","FOOD","RESTAURANT"),MascotSlmServiceTest.session(Map.of()),"부산 음식점 추천해줘");
        var out=selection(4);out.getAsJsonArray("selections").get(0).getAsJsonObject().addProperty("reason","계단이 없고 휠체어로 이동하기 편한 식당이야.");
        var state=JsonParser.parseString("{\"접근성\":\"계단 피하기\"}").getAsJsonObject();
        var answer=catalog().complete(prepared,out,"gamgam-fixture","그 조건으로 추천해줘",state);
        assertTrue(answer.reply().contains("확인하지 못했어"));
        assertEquals("CHECKED",answer.recommendations().get(0).reasonSource());
        assertFalse(answer.recommendations().get(0).reason().contains("계단"));
    }
    @Test void placesWorthVisitingAreNotACountAndTwoPlacesLimitsToTwo()throws Exception{
        var session=MascotSlmServiceTest.session(Map.of());
        assertEquals(3,catalog().prepare(plan("부산","FOOD","RESTAURANT"),session,"부산에서 갈 만한 곳 추천해줘").maxSelections());
        assertEquals(1,catalog().prepare(plan("부산","FOOD","RESTAURANT"),session,"부산 음식점 한 곳만 추천해줘").maxSelections());
        var two=catalog().prepare(plan("부산","","PLACE"),session,"부산 가볼 곳 두 곳만 알려줘");
        assertEquals(2,two.maxSelections());assertEquals(2,catalog().complete(two,selection(1,4,5),"gamgam-fixture").recommendations().size());
    }
    @Test void anUnknownNamedCityIsNotTurnedIntoANationwideSearch()throws Exception{
        var session=MascotSlmServiceTest.session(Map.of());
        var unknown=catalog().prepare(plan("","","PLACE"),session,"감감시 여행지 추천해줘.");
        assertEquals("PLACE_REGION_CLARIFICATION",unknown.problem().fallbackReason());assertTrue(unknown.problem().reply().contains("감감시"));
        assertNull(catalog().prepare(plan("","","PLACE"),session,"다시 추천해줘").problem());
        assertNull(catalog().prepare(plan("","","PLACE"),session,"전주시 가볼 곳 추천해줘").problem());
    }
    @Test void indoorRequestsSayIndoorWasNotCheckedAndCopiedSentencesAreNotQueries()throws Exception{
        var prepared=catalog().prepare(plan("부산","FOOD","RESTAURANT"),MascotSlmServiceTest.session(Map.of()),"비 오는 날 부산 실내 음식점 추천해줘");
        var answer=catalog().complete(prepared,selection(4),"gamgam-fixture","비 오는 날 부산 실내 음식점 추천해줘");
        assertTrue(answer.reply().contains("실내인지 야외인지"),answer.reply());assertTrue(answer.postprocessing().contains("indoor-unverified"));
        var copied=plan("","FOOD","RESTAURANT");copied.addProperty("query","오늘 저녁 메뉴 추천해줘.");
        var result=catalog().prepare(copied,MascotSlmServiceTest.session(Map.of()),"오늘 저녁 메뉴 추천해줘.");
        assertFalse(result.problem()!=null&&result.problem().reply().contains("추천해줘.을"),result.problem()==null?"":result.problem().reply());
    }
    @Test void aReasonCopyingTheCandidateLineIsReplaced()throws Exception{
        var prepared=catalog().prepare(plan("부산","FOOD","RESTAURANT"),MascotSlmServiceTest.session(Map.of()),"부산 음식점 추천해줘");
        var out=selection(4);out.getAsJsonArray("selections").get(0).getAsJsonObject().addProperty("reason","부산식당 (부산 해운대구) 음식 식당에 딱이야.");
        var answer=catalog().complete(prepared,out,"gamgam-fixture","부산 음식점 추천해줘");
        assertEquals("CHECKED",answer.recommendations().get(0).reasonSource());assertFalse(answer.recommendations().get(0).reason().contains("("));
    }
    @Test void aNameDetailIsDescribedAsANameMatch()throws Exception{
        var museums=new MascotPlaceRecommendations(()->List.of(place(10,"부산","부산","26","부산박물관","부산 남구","14","CULTURE")));
        var p=plan("부산","CULTURE","PLACE");p.addProperty("query","박물관");
        assertEquals("부산에서 이름에 ‘박물관’이 들어간 곳",museums.prepare(p,MascotSlmServiceTest.session(Map.of())).label());
    }
    @Test void otherPlacesExcludePriorIdsAndChoosingOneReturnsOne()throws Exception{
        var remembered=Map.<String,Object>of("mascotSeenPlaces",List.of(4L),"mascotLastPlaces",List.of(4L,5L));
        var session=MascotSlmServiceTest.session(remembered);var p=plan("부산","FOOD","RESTAURANT");
        assertEquals(List.of(5L),catalog().prepare(p,session,"앞에서 나온 곳은 빼고 다른 곳 알려줘").candidates().stream().map(Place::placeId).toList());
        var one=catalog().prepare(p,session,"그중 하나만 골라줘");
        assertEquals(1,catalog().complete(one,selection(5,4),"gamgam-fixture").recommendations().size());
        var exhausted=MascotSlmServiceTest.session(Map.of("mascotSeenPlaces",List.of(4L,5L)));
        assertEquals("NO_MATCHING_PLACES",catalog().prepare(p,exhausted,"다른 곳").problem().fallbackReason());
    }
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
    @Test void unverifiedMenuIsNotProvenByRestaurantName()throws Exception{
        for(String menu:List.of("국밥","라멘","우동")){
            var p=plan("부산","FOOD","RESTAURANT");p.addProperty("query",menu);
            assertEquals("UNVERIFIED_FACT_GUIDANCE",catalog().prepare(p,MascotSlmServiceTest.session(Map.of())).problem().fallbackReason());
        }
        var lostQuery=plan("부산","FOOD","RESTAURANT");
        assertEquals("UNVERIFIED_FACT_GUIDANCE",catalog().prepare(lostQuery,MascotSlmServiceTest.session(Map.of()),"부산 우동 추천해줘").problem().fallbackReason());
        assertNull(catalog().prepare(lostQuery,MascotSlmServiceTest.session(Map.of()),"부산 음식점 추천해줘").problem());
        // "뭐 먹지?"는 특정 메뉴가 아니라 먹을 곳 전반을 묻는 말이다.
        for(String message:List.of("부산에서 뭐 먹지?","부산 뭘 먹을까","부산 가면 뭐 먹어야 해?"))
            assertNull(catalog().prepare(lostQuery,MascotSlmServiceTest.session(Map.of()),message).problem(),message);
    }
    @Test void unselectedRegionsDoNotLetTheFirstProvinceCrowdOutOtherEligibleProvinces()throws Exception{
        List<Place> crowded=new ArrayList<>();
        for(int i=1;i<=12;i++)crowded.add(place(i,"부산","부산","26","부산공원"+i,"부산 중구","12","NATURE"));
        crowded.add(place(100,"전북","전북","52","전주공원","전북 전주시","12","NATURE"));
        var helper=new MascotPlaceRecommendations(()->crowded);var session=MascotSlmServiceTest.session(Map.of());
        var diverse=helper.prepare(plan("","NATURE","PLACE"),session).candidates();
        assertEquals(8,diverse.size());assertTrue(diverse.stream().anyMatch(p->p.placeId()==100));
        var requested=helper.prepare(plan("부산","NATURE","PLACE"),session).candidates();
        assertEquals(8,requested.size());assertTrue(requested.stream().allMatch(p->p.provinceName().equals("부산")));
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
    @Test void unsupportedClaimsAreNeverShownAndOtherModelVersionsAreRejected()throws Exception{
        var prepared=catalog().prepare(plan("부산","FOOD","RESTAURANT"),MascotSlmServiceTest.session(Map.of()));var output=selection(4);
        for(String claim:List.of("입장료는 무료고 1000원에 먹을 수 있어.","강릉의 유명한 카페라 딱이야.","대표적인 맛집이야.")){
            output.getAsJsonArray("selections").get(0).getAsJsonObject().addProperty("reason",claim);
            var suggestion=catalog().complete(prepared,output,"gamgam-fixture").recommendations().get(0);
            assertEquals("CHECKED",suggestion.reasonSource(),claim);assertFalse(suggestion.reason().matches(".*(유명|대표|입장료|[0-9]+원).*"),"the claim is never shown");
        }
        assertThrows(IllegalArgumentException.class,()->catalog().complete(prepared,selection(4),"other-model"));
    }
    @Test void selectionInputIsCompactAndCarriesTheVerifiedRequest()throws Exception{
        var p=plan("부산","SEA","PLACE");p.add("excludedThemes",JsonParser.parseString("[\"FOOD\"]"));
        var places=List.of(place(10,"부산","부산","26","송정해수욕장","부산광역시 해운대구 송정동","12","SEA","NATURE"));
        var prepared=new MascotPlaceRecommendations(()->places).prepare(p,MascotSlmServiceTest.session(Map.of()));
        var row=prepared.input().get(0).getAsJsonObject();
        assertEquals(Set.of("id","name","area","themes","restaurant"),row.keySet(),"no street address or duplicate location");
        assertEquals("부산 해운대구",row.get("area").getAsString());
        assertEquals("부산 바다 여행지",prepared.want(),"exclusions are applied to candidates, not repeated to the model");assertEquals(Set.of("음식"),prepared.excludedLabels());
    }
    @Test void textInTheUsersVoiceIsReplacedFromVerifiedFieldsAndMarked()throws Exception{
        var prepared=catalog().prepare(plan("부산","FOOD","RESTAURANT"),MascotSlmServiceTest.session(Map.of()));
        var output=selection(4,5);output.addProperty("reply","부산 음식점 추천해줘");
        output.getAsJsonArray("selections").get(0).getAsJsonObject().addProperty("reason","부산식당은 음식 테마로 추천해줘");
        var answer=catalog().complete(prepared,output,"gamgam-fixture","부산 음식점 추천해줘");
        assertEquals("MODEL",answer.generationMode());assertEquals("checked-reasons",answer.postprocessing());
        assertEquals("부산 먹을 곳으로 두 곳 골라봤어!",answer.reply(),"the introduction states only the verified request");
        var first=answer.recommendations().get(0);assertEquals("CHECKED",first.reasonSource());
        assertEquals("부산 해운대구에 있는 음식 테마 식당이라 부산 먹을 곳에 맞아.",first.reason());
        var second=answer.recommendations().get(1);assertEquals("MODEL",second.reasonSource());assertEquals("요청한 지역 안에 있는 음식 테마의 식당이야.",second.reason());
        assertEquals("none",catalog().complete(prepared,selection(4),"gamgam-fixture","부산 음식점 추천해줘").postprocessing());
    }
    @Test void serviceSendsTheRequestSummaryAndUserMessageToTheChecks(){
        var service=service((e,input,d)->{
            if(input.get("task").getAsString().equals("understand"))return plan("부산","FOOD","RESTAURANT");
            assertEquals("부산 먹을 곳",input.get("want").getAsString());
            var out=selection(4);out.addProperty("reply","부산 맛집 알려줘");return out;
        });
        var answer=service.answer(MascotSlmServiceTest.body("부산 맛집 알려줘"),MascotSlmServiceTest.session(Map.of()));
        assertEquals("부산 먹을 곳으로 한 곳 골라봤어!",answer.reply());assertEquals("none",answer.postprocessing());
    }
    @Test void reasonsNamingAnotherDistrictAnExcludedThemeOrATemplateSlotAreReplaced()throws Exception{
        var p=plan("부산","FOOD","RESTAURANT");p.add("excludedThemes",JsonParser.parseString("[\"CAFE\"]"));
        var prepared=catalog().prepare(p,MascotSlmServiceTest.session(Map.of()));
        for(String wrong:List.of("사하구 음식 테마라 부산 먹을 곳에 딱이야.","카페 말고 음식 테마라 딱이야.","[area] 음식 테마라 딱이야.","해운대구에 있는 음식 테마 식당으로",
                "해운대구 부산국밥집 음식 식당에 딱이야.","해운대구 숯불 맛집에 딱이야.")){
            var output=selection(4);output.getAsJsonArray("selections").get(0).getAsJsonObject().addProperty("reason",wrong);
            var suggestion=catalog().complete(prepared,output,"gamgam-fixture","부산 맛집").recommendations().get(0);
            assertEquals("CHECKED",suggestion.reasonSource(),wrong);assertTrue(suggestion.reason().startsWith("부산 해운대구에 있는"),suggestion.reason());
        }
        var own=selection(4);own.getAsJsonArray("selections").get(0).getAsJsonObject().addProperty("reason","해운대구 음식 테마라 부산 먹을 곳에 딱이야.");
        assertEquals("MODEL",catalog().complete(prepared,own,"gamgam-fixture","부산 맛집").recommendations().get(0).reasonSource());
    }
    @Test void secondStageFailureIsBasicGuidanceRatherThanFakeModelSuccess(){
        var service=service((e,input,d)->{if(input.get("task").getAsString().equals("understand"))return plan("부산","FOOD","RESTAURANT");throw new TimeoutException();});
        var answer=service.answer(MascotSlmServiceTest.body("부산 음식점 추천해줘"),MascotSlmServiceTest.session(Map.of()));assertEquals("RULES",answer.generationMode());assertEquals("none",answer.modelVersion());assertTrue(answer.recommendations().isEmpty());
    }
}
