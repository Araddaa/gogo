package com.gogo.ai;

import jakarta.servlet.http.HttpSession;
import java.lang.reflect.Proxy;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import static org.junit.jupiter.api.Assertions.*;

class MascotWebSearchTest {
    @Test void distinguishesSearchCapabilityFromSearchRequests(){
        for(String question:List.of("너는 인터넷에서 실시간으로 검색할 수 있어?","웹 검색 가능해?","네 기능을 알려줘.")){
            assertTrue(MascotWebSearch.capabilityQuestion(question),question);
            assertFalse(MascotWebSearch.explicit(question),question);
        }
        for(String question:List.of("인터넷에서 성심당 검색해줄 수 있어?","경복궁 운영시간을 웹 검색해줘","네이버에서 성심당 검색해줘")){
            assertFalse(MascotWebSearch.capabilityQuestion(question),question);
            assertTrue(MascotWebSearch.explicit(question),question);
        }
    }
    private static final Map<String,String> ON=Map.of("GOGO_MASCOT_WEB_SEARCH_ENABLED","true");
    private static final String HTML="""
        <div id="main_pack"><section class="api_subject_bx">
        <a href="https://map.naver.com/p/entry/place/11871325">성심당 본점</a>
        <p>성심당 본점 대전 중구 영업시간 안내. 방문 전 공식 안내 확인.</p>
        <a href="https://map.naver.com/p/entry/place/11871325">더보기</a>
        </section><section class="api_subject_bx"><a href="https://example.org/other">부산 식당</a>관련 없는 정보</section></div>
        """;
    private static final Clock CLOCK=Clock.fixed(Instant.parse("2026-10-08T02:00:00Z"),ZoneOffset.UTC);
    static HttpSession session(Map<String,Object> values){return (HttpSession)Proxy.newProxyInstance(HttpSession.class.getClassLoader(),new Class<?>[]{HttpSession.class},(p,m,a)->switch(m.getName()){
        case "getAttribute"->values.get(a[0]);case "setAttribute"->{values.put((String)a[0],a[1]);yield null;}case "removeAttribute"->values.remove(a[0]);default->null;});}
    private static HttpSession session(){return session(new HashMap<>());}
    private static MascotWebSearch engine(){return new MascotWebSearch(url->new MascotWebSearch.Page(200,HTML),CLOCK);}
    @Test void keylessSearchProvidesRelevantSourcesAndOriginalTimeOnCacheHit(){
        var calls=new AtomicInteger();var engine=new MascotWebSearch(url->{calls.incrementAndGet();assertTrue(url.startsWith("https://search.naver.com/search.naver?query="));return new MascotWebSearch.Page(200,HTML);},CLOCK);
        var first=engine.search("인터넷에서 성심당 본점 영업시간 검색해줘",session(),ON);
        assertEquals("WEB_SEARCH_RESULTS",first.fallbackReason());assertEquals("성심당 본점 영업시간",first.webSearch().query());
        assertEquals(1,first.webSearch().sources().size());assertFalse(first.webSearch().cached());assertTrue(first.reply().contains("발췌"));
        var second=engine.search("성심당 본점 영업시간 검색해줘",session(),ON);
        assertTrue(second.webSearch().cached());assertEquals(first.webSearch().searchedAt(),second.webSearch().searchedAt());assertEquals(1,calls.get());
    }
    @Test void declinesSecretsAndDisabledSearchBeforeFetching(){
        var engine=new MascotWebSearch(url->{throw new AssertionError("must not fetch");},CLOCK);
        for(String text:List.of("API 키 secret 인터넷 검색해줘","010-1234-5678 검색해줘","foo@example.org 검색해줘","계좌번호 123 검색해줘"))assertEquals("WEB_SEARCH_PRIVATE",engine.search(text,session(),ON).fallbackReason());
        assertEquals("WEB_SEARCH_DISABLED",engine.search("성심당 검색해줘",session(),Map.of()).fallbackReason());
        assertFalse(MascotWebSearch.explicit("검색하지 마 성심당 알려줘"));assertNull(engine.direct("성심당 영업시간 검색하지마",session(),ON));
        assertEquals("WEB_SEARCH_NEEDS_PLACE",engine.search("입장료는 무료야?",session(),ON).fallbackReason());
        assertTrue(MascotWebSearch.explicit("성심당 검색 해 줘"));
    }
    @Test void routingKeepsTravelConditionsGamesAndCasualChatLocal(){
        assertTrue(MascotWebSearch.automatic("성심당 본점 영업시간 알려줘"));assertTrue(MascotWebSearch.automatic("그 가게 주차 가능해?"));
        assertTrue(MascotWebSearch.automatic("대전 성심당 본점 주소 알려줘"));
        for(String text:List.of("강아지 좋아해","주차 편한 곳 추천해줘","여행 조건 정리해줘","룰렛 가격 알려줘","마법왕국 영업시간 알려줘","주의노트 주차 후기 알려줘",
                "여행지 상세 정보에 뭐가 나와?","여행방 링크 정보 알려줘"))assertFalse(MascotWebSearch.automatic(text),text);
        var original=new MascotSlmService.Reply("지역을 알려줘","RULES","none","PLACE_REGION_CLARIFICATION");
        assertSame(original,engine().afterMissing("맛집 추천해줘",session(),ON,original));
        // A general place request with no catalog match keeps the notice; searching it returned ads and forum posts.
        var none=new MascotSlmService.Reply("지금 조건에 맞는 장소를 DB에서 찾지 못했어.","RULES","none","NO_MATCHING_PLACES");
        for(String text:List.of("부천에 있는 장소 추천해줘","낭만있는 장소 추천해줘","거창에 관광명소 추천해줘"))assertSame(none,engine().afterMissing(text,session(),ON,none),text);
        assertTrue(MascotWebSearch.genericPlaceRequest("부산 음식점 추천해줘"));assertFalse(MascotWebSearch.genericPlaceRequest("성심당 본점 추천해줘"));
    }
    @Test void powerLinkAdsAreNotSources(){
        String ads="<div id='main_pack'><section class='api_subject_bx'>부천 장소 관련 광고 이 광고가 표시된 이유<a href='https://ads.naver.com/help'>도움말</a></section>"
            +"<section class='api_subject_bx'><a href='https://adcr.naver.com/x'>부천 장소 할인</a>부천 장소</section>"
            +"<section class='api_subject_bx'><a href='https://example.org/park'>부천 장소 공원 안내</a>부천 장소 공원</section></div>";
        var sources=MascotWebSearch.parse(ads,"부천 장소");
        assertEquals(1,sources.size());assertEquals("https://example.org/park",sources.get(0).url());
    }
    @Test void followsOnlyOneVerifiedPlaceOrPreviousSuccessfulSearch(){
        assertEquals("WEB_SEARCH_NEEDS_PLACE",engine().search("그 가게 영업시간 알려줘",session(),ON).fallbackReason());
        var values=new HashMap<String,Object>();values.put("mascotLastPlaceNames",List.of("성심당 본점"));values.put("user","PRIVATE_USER");
        var engine=engine();var s=session(values);
        assertEquals("WEB_SEARCH_RESULTS",engine.search("그 가게 영업시간 알려줘",s,ON).fallbackReason());
        assertFalse(engine.search("거기 주차 괜찮아?",s,ON).webSearch().query().contains("PRIVATE_USER"));
        values.remove("mascotWebSearchQuery");values.put("mascotLastPlaceNames",List.of("성심당 본점","다른 가게"));
        assertEquals("WEB_SEARCH_NEEDS_PLACE",engine.search("그곳 알려줘",s,ON).fallbackReason());
    }
    @Test void blockingEmptyAndTimeoutHaveHonestMessagesAndDirectSearchLinks(){
        for(var page:List.of(new MascotWebSearch.Page(429,"blocked"),new MascotWebSearch.Page(200,"사람인지 확인 captcha"))){
            var reply=new MascotWebSearch(url->page,CLOCK).search("성심당 검색해줘",session(),ON);
            assertEquals("WEB_SEARCH_BLOCKED",reply.fallbackReason());assertTrue(reply.webSearch().sources().isEmpty());assertNotNull(reply.webSearch().searchUrl());
        }
        assertEquals("WEB_SEARCH_EMPTY",engine().search("없는카페987 검색해줘",session(),ON).fallbackReason());
        var down=new MascotWebSearch(url->{throw new java.net.SocketTimeoutException();},CLOCK).search("성심당 검색해줘",session(),ON);
        assertEquals("WEB_SEARCH_UNAVAILABLE",down.fallbackReason());assertNotNull(down.webSearch().searchUrl());
        var scriptOnly=new MascotWebSearch(url->new MascotWebSearch.Page(200,HTML+"<script>const captchaApi='https://captcha.nid.naver.com';</script>"),CLOCK);
        assertEquals("WEB_SEARCH_RESULTS",scriptOnly.search("성심당",session(),ON).fallbackReason());
    }
    @Test void parserRejectsUnrelatedResultsUnsafeLinksAndExecutableMarkup(){
        assertTrue(MascotWebSearch.parse(HTML,"대전 없는카페987").isEmpty());
        for(String url:List.of("javascript:alert(1)","data:text/html,evil","file:///secret","http://127.0.0.1/a","https://host.local/a","https://user:pass@example.org/a","https://example.org:8888/a","https://search.naver.com/foo"))assertNull(MascotWebSearch.safeUrl(url),url);
        String hostile="<div id='main_pack'><section class='api_subject_bx'><a href='https://example.org/a'>성심당 &lt;img onerror=evil()&gt;</a><script>secret()</script><p>성심당 공개 정보</p></section></div>";
        var sources=MascotWebSearch.parse(hostile,"성심당");assertEquals(1,sources.size());assertFalse(sources.get(0).excerpt().contains("secret()"));assertTrue(sources.get(0).title().contains("<img"));
        var duplicate=HTML.replace("</div>","<section class='api_subject_bx'><a href='https://map.naver.com/p/entry/place/11871325?entry=plt'>성심당 본점 더보기</a>성심당 다른 발췌</section></div>");
        assertEquals(1,MascotWebSearch.parse(duplicate,"성심당").size());
        String noise="<div id='main_pack'><section class='api_subject_bx'>네이버 메이트 성심당<a href='https://cafe.naver.com/publisher'>커뮤니티 프로필</a></section><section class='api_subject_bx'>성심당<a href='https://m.naver.com/shorts'>새 창 열림</a></section></div>";
        assertTrue(MascotWebSearch.parse(noise,"성심당").isEmpty());
        assertTrue(MascotWebSearch.parse("<div id='main_pack'><section class='api_subject_bx'>성심당<a href='https://clip.naver.com/@creator'>작성자 프로필</a></section></div>","성심당").isEmpty());
    }
    @Test void concurrentSameSessionDoesNotSendDuplicateRequests()throws Exception{
        var started=new CountDownLatch(1);var finish=new CountDownLatch(1);var count=new AtomicInteger();
        var engine=new MascotWebSearch(url->{count.incrementAndGet();started.countDown();assertTrue(finish.await(3,TimeUnit.SECONDS));return new MascotWebSearch.Page(200,HTML);},CLOCK);
        var executor=Executors.newSingleThreadExecutor();var s=session();
        try{var pending=executor.submit(()->engine.search("성심당",s,ON));assertTrue(started.await(3,TimeUnit.SECONDS));
            assertEquals("WEB_SEARCH_BUSY",engine.search("성심당",s,ON).fallbackReason());finish.countDown();assertEquals("WEB_SEARCH_RESULTS",pending.get(3,TimeUnit.SECONDS).fallbackReason());assertEquals(1,count.get());
        }finally{finish.countDown();executor.shutdownNow();}
    }
    @Test void expiresCacheAndLimitsFreshFetches(){
        class MutableClock extends Clock {Instant now=CLOCK.instant();public ZoneId getZone(){return ZoneOffset.UTC;}public Clock withZone(ZoneId zone){return this;}public Instant instant(){return now;}}
        var clock=new MutableClock();var count=new AtomicInteger();var engine=new MascotWebSearch(url->{count.incrementAndGet();return new MascotWebSearch.Page(200,HTML);},clock);
        assertEquals("WEB_SEARCH_RESULTS",engine.search("성심당",session(),ON).fallbackReason());clock.now=clock.now.plusSeconds(301);
        assertFalse(engine.search("성심당",session(),ON).webSearch().cached());assertEquals(2,count.get());
        for(int i=0;i<9;i++)engine.search("없는장소"+i,session(),ON);
        assertEquals("WEB_SEARCH_LIMIT",engine.search("없는장소99",session(),ON).fallbackReason());
        assertEquals("WEB_SEARCH_RESULTS",engine.search("성심당",session(),ON).fallbackReason());
        clock.now=clock.now.plusSeconds(61);assertEquals("WEB_SEARCH_EMPTY",engine.search("없는장소99",session(),ON).fallbackReason());
    }
    @Test void serviceRoutesFactsBeforeLocalModelAndDoesNotTrustClientPlaceNames(){
        var service=new MascotSlmService(()->ON,(e,i,d)->{throw new AssertionError("no local model required");},new MascotPlaceRecommendations(),new MascotNoteSummary(),engine());
        assertEquals("WEB_SEARCH_RESULTS",service.answer(MascotSlmServiceTest.body("성심당 본점 영업시간 알려줘"),session()).fallbackReason());
        var question=MascotSlmServiceTest.body("그곳 영업시간 검색해줘");question.addProperty("placeName","성심당");
        assertEquals("WEB_SEARCH_NEEDS_PLACE",service.answer(question,session()).fallbackReason());
    }
    @Test void searchContextDoesNotReuseOldNotesAndSourceFollowupsNeverAskModel(){
        var values=new HashMap<String,Object>();values.put("mascotNotePlace",100L);values.put("mascotNotePending",true);var s=session(values);
        var engine=engine();var service=new MascotSlmService(()->ON,(e,i,d)->{throw new AssertionError("web sources must not be invented by the model");},new MascotPlaceRecommendations(),new MascotNoteSummary(),engine);
        assertEquals("WEB_SEARCH_RESULTS",service.answer(MascotSlmServiceTest.body("성심당본점영업시간 검색해줘"),s).fallbackReason());
        assertNull(values.get("mascotNotePlace"));assertNull(values.get("mascotNotePending"));
        assertTrue(service.answer(MascotSlmServiceTest.body("출처는?"),s).webSearch().cached());
        assertEquals("WEB_SEARCH_EVIDENCE",service.answer(MascotSlmServiceTest.body("확실해?"),s).fallbackReason());
    }
    @Test void serviceFallsBackToSearchOnlyWhenCatalogReallyHasNoMatch(){
        var config=new HashMap<>(ON);config.put("GOGO_MASCOT_SLM_ENABLED","true");
        var catalog=new MascotPlaceRecommendations(()->List.of(new com.gogo.model.Place(1,1,"대전","30","대전","대전박물관","대전 중구",36,127,"TEST","1","V1",List.of("CULTURE"),"14",null,null)));
        var service=new MascotSlmService(()->config,(e,i,d)->MascotPlaceRecommendationsTest.plan("대전","FOOD","RESTAURANT"),catalog,new MascotNoteSummary(),engine());
        assertEquals("WEB_SEARCH_RESULTS",service.answer(MascotSlmServiceTest.body("대전 성심당 추천해줘"),session()).fallbackReason());
    }
    @Test @EnabledIfSystemProperty(named="gogo.webSearch.fixture",matches="true")
    void recordedPublicHtmlParsesRealPlaceLinks()throws Exception{
        var sources=MascotWebSearch.parse(Files.readString(Path.of("target/mascot-search-naver-probe.html")),"성심당 본점 영업시간");
        assertFalse(sources.isEmpty());assertTrue(sources.stream().anyMatch(s->s.url().contains("map.naver.com")&&s.excerpt().contains("영업시간")));System.out.println("Recorded public HTML: "+sources.size()+" relevant sources");
    }
    @Test @EnabledIfSystemProperty(named="gogo.webSearch.live",matches="true")
    void livePublicSearch(){
        var reply=new MascotWebSearch().search("성심당 본점 영업시간 검색해줘",session(),ON);
        System.out.println("Public search: "+reply.fallbackReason()+"; source count="+(reply.webSearch()==null?0:reply.webSearch().sources().size()));
        assertEquals("WEB_SEARCH_RESULTS",reply.fallbackReason());assertFalse(reply.webSearch().sources().isEmpty());
    }
}
