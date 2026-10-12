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
    /** 위치 질문은 모델이 지어내지 않게 DB 주소로 답하고, DB에 없으면 모른다고 답한다 (모델을 부르지 않는다). */
    @Test void locationQuestionsAreAnsweredFromTheCatalogNotTheModel(){
        var places=new ArrayList<>(PLACES);
        places.add(place(20,"경북","경북","47","불국사","경상북도 경주시 불국로 385","12","CULTURE"));
        places.add(place(21,"경북","경북","47","[백년가게] 월성 매운탕","경상북도 포항시 남구 오천읍","39","FOOD"));
        var service=new MascotSlmService(()->Map.of("GOGO_MASCOT_SLM_ENABLED","true"),(e,input,d)->{throw new AssertionError("location must not reach the model");},new MascotPlaceRecommendations(()->places));
        var found=service.answer(MascotSlmServiceTest.body("불국사는 어디에 있어?"),MascotSlmServiceTest.session(Map.of()));
        assertEquals("불국사는 경상북도 경주시 불국로 385에 있어. 여행지 자료(한국관광공사 등)에 등록된 주소야.",found.reply());
        assertEquals("PLACE_LOCATION",found.fallbackReason());
        assertTrue(service.answer(MascotSlmServiceTest.body("월성 매운탕 위치 알려줘"),MascotSlmServiceTest.session(Map.of())).reply().contains("포항시"));
        var unknown=service.answer(MascotSlmServiceTest.body("동의대학교는 어디에 있어?"),MascotSlmServiceTest.session(Map.of()));
        assertEquals("UNVERIFIED_FACT_GUIDANCE",unknown.fallbackReason());
        assertTrue(unknown.reply().startsWith("동의대학교의 위치는 내가 가진 여행지 자료에서 확인되지 않아"),unknown.reply());
        assertFalse(unknown.reply().contains("성남"));
        assertTrue(unknown.reply().contains("'동의대학교'를 검색"),unknown.reply());
        // 같은 이름이 여러 곳이면 모두 알려 주고, "(서울)"처럼 구분 표시가 붙은 곳과 이름이 이어지는 식당은 뒤로 둔다.
        var many=new ArrayList<>(PLACES);
        many.add(place(30,"서울","서울","11","불국사(서울)","서울특별시 강남구","12","CULTURE"));
        many.add(place(31,"경북","경북","47","경주 불국사 [유네스코 세계유산]","경상북도 경주시 불국로 385","12","CULTURE"));
        many.add(place(32,"경북","경북","47","불국사밀면","경상북도 경주시","39","FOOD"));
        var ambiguous=new MascotSlmService(()->Map.of("GOGO_MASCOT_SLM_ENABLED","true"),(e,input,d)->{throw new AssertionError();},new MascotPlaceRecommendations(()->many))
            .answer(MascotSlmServiceTest.body("불국사는 어디에 있어?"),MascotSlmServiceTest.session(Map.of())).reply();
        assertTrue(ambiguous.indexOf("경주시 불국로")<ambiguous.indexOf("강남구"),ambiguous);
        assertFalse(ambiguous.contains("밀면"),ambiguous);
    }
    /** 별칭(place-aliases.tsv)과 흔한 접미어 차이로도 DB 여행지를 찾고, 등록된 이름을 함께 알려 준다. */
    @Test void locationQuestionsFindAliasesAndSuffixVariants(){
        var places=new ArrayList<>(PLACES);
        places.add(place(40,"서울","서울","11","남산서울타워","서울특별시 용산구 남산공원길 105","12","CITY"));
        places.add(place(41,"강원","강원","51","경포해수욕장","강원특별자치도 강릉시 창해로 514","12","SEA"));
        places.add(place(42,"부산","부산","26","자갈치시장","부산광역시 중구 자갈치해안로 52","38","CITY"));
        places.add(place(43,"경북","경북","47","경주 동궁과 월지","경상북도 경주시 원화로 102","12","CULTURE"));
        places.add(place(44,"서울","서울","11","동대문디자인플라자(DDP)","서울특별시 중구 을지로 281","14","CULTURE"));
        places.add(place(45,"경기","경기","41","수원 화성 [유네스코 세계유산]","경기도 수원시 팔달구 정조로 825","12","CULTURE"));
        var service=new MascotSlmService(()->Map.of("GOGO_MASCOT_SLM_ENABLED","true"),(e,input,d)->{throw new AssertionError("location must not reach the model");},new MascotPlaceRecommendations(()->places));
        java.util.function.Function<String,String> ask=q->service.answer(MascotSlmServiceTest.body(q),MascotSlmServiceTest.session(Map.of())).reply();
        assertEquals("남산타워는 여행지 자료에 '남산서울타워'로 등록돼 있어. 서울특별시 용산구 남산공원길 105에 있어.",ask.apply("남산타워는 어디에 있어?"));
        assertEquals("안압지는 여행지 자료에 '경주 동궁과 월지'로 등록돼 있어. 경상북도 경주시 원화로 102에 있어.",ask.apply("안압지 어디야?"));
        assertEquals("DDP는 여행지 자료에 '동대문디자인플라자(DDP)'로 등록돼 있어. 서울특별시 중구 을지로 281에 있어.",ask.apply("DDP 위치 알려줘"));
        assertEquals("수원 화성 [유네스코 세계유산]은 경기도 수원시 팔달구 정조로 825에 있어. 여행지 자료(한국관광공사 등)에 등록된 주소야.",ask.apply("수원화성은 어디에 있어?"));
        assertTrue(ask.apply("경포해변 어디에 있어?").contains("'경포해수욕장'으로 등록돼 있어. 강원특별자치도 강릉시"));
        {String r=ask.apply("자갈치는 어디에 있어?");assertTrue(r.startsWith("자갈치시장은 부산광역시 중구 자갈치해안로 52에 있어."),r);}
        assertTrue(ask.apply("서울타워 어디야").contains("남산서울타워"));
    }
    /** 오타는 자모 단위로 비슷한 이름을 찾고, 추측이라는 걸 먼저 말한다. 비슷한 곳이 없으면 여전히 모른다고 답한다. */
    @Test void locationQuestionsToleratesTypos(){
        var places=new ArrayList<>(PLACES);
        places.add(place(50,"경북","경북","47","경주 불국사 [유네스코 세계유산]","경상북도 경주시 불국로 385","12","CULTURE"));
        places.add(place(51,"서울","서울","11","남산서울타워","서울특별시 용산구 남산공원길 105","12","CITY"));
        places.add(place(52,"부산","부산","26","해운대해수욕장","부산광역시 해운대구 해운대해변로 264","12","SEA"));
        var service=new MascotSlmService(()->Map.of("GOGO_MASCOT_SLM_ENABLED","true"),(e,input,d)->{throw new AssertionError("location must not reach the model");},new MascotPlaceRecommendations(()->places));
        java.util.function.Function<String,String> ask=q->service.answer(MascotSlmServiceTest.body(q),MascotSlmServiceTest.session(Map.of())).reply();
        assertEquals("혹시 '경주 불국사 [유네스코 세계유산]' 말이야? 경상북도 경주시 불국로 385에 있어. 이름이 조금 달라서 비슷한 곳을 찾았으니 맞는지 확인해 줘.",ask.apply("불극사는 어디에 있어?"));
        assertTrue(ask.apply("남선타워 어딨어?").startsWith("혹시 '남산서울타워' 말이야? 서울특별시 용산구"),"별칭의 오타");
        assertTrue(ask.apply("해운데해수욕장 어디 잇어?").startsWith("혹시 '해운대해수욕장' 말이야?"),"이름과 질문의 오타");
        assertTrue(ask.apply("동의대학교는 어디에 있어?").startsWith("동의대학교의 위치는 내가 가진 여행지 자료에서 확인되지 않아"));
        assertTrue(ask.apply("부산숲 어디야?").startsWith("부산숲의 위치는"),"두 글자 차이는 다른 곳(전주숲·군산숲)으로 추측하지 않는다");
    }
    /** 지역 이름은 오타로 보고 다른 여행지를 고르지 않고, 지역이라고 답한다. 주소가 같은 중복 등록은 하나로 보여 준다. */
    @Test void regionNamesAreNotGuessedAndSameAddressDuplicatesCollapse(){
        var places=new ArrayList<>(PLACES);
        places.add(place(60,"부산","부산","26","감천문화마을","부산광역시 사하구 감내2로 203","12","CULTURE"));
        places.add(place(61,"부산","부산","26","부산 감천문화마을","부산광역시 사하구 감내2로 203 (감천동)","12","CULTURE"));
        places.add(place(62,"경기","경기","41","제부도","경기도 화성시 서신면 해안길 421-12","12","SEA"));
        var service=new MascotSlmService(()->Map.of("GOGO_MASCOT_SLM_ENABLED","true"),(e,input,d)->{throw new AssertionError("location must not reach the model");},new MascotPlaceRecommendations(()->places));
        java.util.function.Function<String,String> ask=q->service.answer(MascotSlmServiceTest.body(q),MascotSlmServiceTest.session(Map.of())).reply();
        assertEquals("전주는 여행지가 아니라 지역 이름이야(전북특별자치도 전주시). 그 지역에서 가볼 곳이 궁금하면 '전주 여행지 추천해줘'라고 말해 줘!",ask.apply("전주는 어디에 있어?"));
        assertTrue(ask.apply("부산은 어디에 있어?").startsWith("부산은 여행지가 아니라 지역 이름이야"));
        places.add(place(63,"전북","전북","52","아르떼뮤지엄 전주","전북특별자치도 전주시 완산구","14","CULTURE"));
        assertTrue(ask.apply("전주 어디에 있어?").startsWith("전주는 여행지가 아니라 지역 이름이야"),"지역 이름이 뒤에 붙은 여행지보다 지역을 먼저 본다");
        String gamcheon=ask.apply("감천문화마을 어디야?");
        assertTrue(gamcheon.contains("부산광역시 사하구 감내2로 203에 있어")||gamcheon.contains("감내2로 203 (감천동)에 있어"),gamcheon);
        assertFalse(gamcheon.contains("여러 곳"),gamcheon);
    }
    @Test void jamoDistanceCountsOneSyllableTypoAsOneLetter(){
        assertEquals(1,MascotPlaceRecommendations.distance(MascotPlaceRecommendations.jamo("불극사"),MascotPlaceRecommendations.jamo("불국사"),2));
        assertEquals(1,MascotPlaceRecommendations.distance(MascotPlaceRecommendations.jamo("남선타워"),MascotPlaceRecommendations.jamo("남산타워"),2));
        assertEquals(3,MascotPlaceRecommendations.distance(MascotPlaceRecommendations.jamo("동의대학교"),MascotPlaceRecommendations.jamo("남산서울타워"),2),"limit을 넘으면 limit+1");
    }
    @Test void aliasFileIsLoadedAndSuffixesAreNotAddedToTwoLetterNames(){
        assertTrue(MascotPlaceRecommendations.ALIASES.size()>=20);
        assertEquals(Set.of("남산서울타워"),MascotPlaceRecommendations.ALIASES.get(MascotPlaceRecommendations.nameKey("N 서울타워")));
        assertFalse(MascotPlaceRecommendations.ALIASES.containsKey("화성"),"화성은 행성·화성시와 헷갈린다");
        assertEquals(Set.of("우도"),MascotPlaceRecommendations.variants("우도"));
        assertTrue(MascotPlaceRecommendations.variants("경포해변").contains("경포해수욕장"));
        assertTrue(MascotPlaceRecommendations.variants("자갈치").contains("자갈치시장"));
    }
    @Test void locationSubjectSkipsSiteScreensAndPronouns(){
        assertEquals("불국사",MascotSlmService.locationSubject("불국사는 어디에 있어?"));
        assertEquals("부산 시민공원",MascotSlmService.locationSubject("부산 시민공원 어디야"));
        assertEquals("동의대학교",MascotSlmService.locationSubject("동의대학교 주소 알려줘"));
        assertEquals("해운대",MascotSlmService.locationSubject("해운대는 어느 지역에 있어?"));
        for(String message:List.of("보관함은 어디에 있어?","로그인 버튼 어디에 있어?","너는 어디에 있어?","거기 어디야?","타로 게임은 어디에 있어?","부산 바다 추천해줘","어디 갈까?"))
            assertNull(MascotSlmService.locationSubject(message),message);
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
