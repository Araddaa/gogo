package com.gogo.repository;

import com.gogo.config.ApiException;
import com.gogo.service.TravelNoteService;
import org.junit.jupiter.api.*;
import java.sql.SQLException;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

class TravelNoteRepositoryTest {
    TravelNoteFixture f;
    @BeforeEach void setup() throws Exception { f=new TravelNoteFixture(); }
    @AfterEach void close() throws Exception { if(f!=null)f.close(); }
    static void denied(int status,org.junit.jupiter.api.function.Executable call) {
        assertEquals(status,assertThrows(ApiException.class,call).status);
    }
    @SuppressWarnings("unchecked") static List<Map<String,Object>> items(Map<String,Object> result) { return (List<Map<String,Object>>)result.get("items"); }
    @Test void migrationIsAdditiveAndRepeatable() throws Exception {
        long id=f.create("테스트","2026-10-05");f.migrate();
        assertEquals(4,f.count("APP_USER"));assertEquals(3,f.count("TOURISM_PLACE"));assertEquals(7,f.count("TRAVEL_NOTE_TAG"));
        assertEquals(id,f.notes.detail(id,null,false).get("postId"));
    }
    @Test void crudUsesTrustedCatalogAndOwnerAndCascades() throws Exception {
        var body=f.draft("<script>alert(1)</script>","2026-10-05");body.addProperty("userId",2);body.addProperty("placeName","가짜 장소");
        long id=((Number)f.service.submit(1,body).get("postId")).longValue();
        var note=f.notes.detail(id,1L,false);assertEquals("경복궁",note.get("placeName"));assertEquals("<script>alert(1)</script>",note.get("title"));assertEquals(true,note.get("mine"));
        assertEquals("2026-10-05",note.get("visitDate"));assertEquals("2026-10-06 00:00",note.get("createdAt"));
        body.addProperty("action","UPDATE");body.addProperty("postId",id);body.addProperty("title","수정한 글");
        denied(403,()->f.service.submit(2,body));denied(403,()->f.notes.delete(2,id));denied(401,()->f.notes.delete(4,id));
        f.service.submit(1,body);assertEquals("수정한 글",f.notes.detail(id,null,false).get("title"));
        f.notes.helpful(2,id,true);f.notes.report(2,id,"AD","설명");f.notes.delete(1,id);
        denied(404,()->f.notes.detail(id,null,false));assertEquals(0,f.count("TRAVEL_NOTE_POST_TAG"));assertEquals(0,f.count("TRAVEL_NOTE_HELPFUL"));assertEquals(0,f.count("TRAVEL_NOTE_REPORT"));
    }
    @Test void unavailablePlacesAreRejectedBeforeSaving() {
        var body=f.draft("제목","2026-10-05");body.addProperty("placeId",300);
        assertTrue(assertThrows(TravelNoteService.ValidationException.class,()->f.service.submit(1,body)).fields.containsKey("placeId"));
    }
    @Test void searchTagsPagesAndThreeOrders() throws Exception {
        for(int i=0;i<12;i++)f.create("대기 안내 "+i,i==0?"2026-10-05":"2026-10-01");
        var latest=f.notes.list(TravelNoteService.query(null,null,null,null),null);
        assertEquals(12L,latest.get("total"));assertEquals(2,latest.get("pages"));assertEquals(10,items(latest).size());
        long newest=(Long)items(latest).get(0).get("postId");assertEquals("대기 안내 11",items(latest).get(0).get("title"));
        var visited=f.notes.list(TravelNoteService.query("경복궁","WAIT","visited","1"),null);long oldest=(Long)items(visited).get(0).get("postId");assertNotEquals(newest,oldest);
        f.notes.helpful(2,oldest,true);assertEquals(oldest,items(f.notes.list(TravelNoteService.query("종로구",null,"helpful","1"),null)).get(0).get("postId"));
        assertEquals(2,items(f.notes.list(TravelNoteService.query(null,null,null,"999"),null)).size());
        var missing=f.notes.list(TravelNoteService.query("없는 검색어",null,null,null),null);assertEquals(0L,missing.get("total"));assertEquals(false,missing.get("emptyBoard"));
        assertEquals(0L,f.notes.list(TravelNoteService.query(null,"PARKING",null,null),null).get("total"));
        assertEquals(0L,f.notes.list(TravelNoteService.query("%' OR 1=1 --",null,null,null),null).get("total"));
    }
    @Test void percentAndUnderscoreAreLiteralSearchCharacters() throws Exception {
        var body=f.draft("해안 길","2026-10-01");body.addProperty("placeId",200);f.service.submit(1,body);f.create("일반 경로","2026-10-02");
        assertEquals(1L,f.notes.list(TravelNoteService.query("%_",null,null,null),null).get("total"));
        assertEquals(1L,f.notes.list(TravelNoteService.query("제주",null,null,null),null).get("total"));
    }
    @Test void noPostsHasDifferentEmptyStateAndCatalogSearchIsReused() throws Exception {
        assertEquals(true,f.notes.list(TravelNoteService.query("검색",null,null,null),null).get("emptyBoard"));
        assertEquals(100L,f.notes.searchPlaces("경복궁").get(0).get("placeId"));assertTrue(f.notes.searchPlaces("없는장소").isEmpty());
        denied(400,()->f.notes.searchPlaces("a"));
    }
    @Test void concurrentHelpfulRequestsAreIdempotentAndUniqueInDatabase() throws Exception {
        long id=f.create("도움","2026-10-05");
        parallel(24,()->f.notes.helpful(2,id,true));assertEquals(1,f.count("TRAVEL_NOTE_HELPFUL"));
        assertEquals(1L,f.notes.detail(id,null,false).get("helpfulCount"));
        assertThrows(SQLException.class,()->f.execute("INSERT INTO TRAVEL_NOTE_HELPFUL(POST_ID,USER_ID) VALUES("+id+",2)"));
        f.notes.helpful(3,id,true);assertEquals(2L,f.notes.detail(id,null,false).get("helpfulCount"));
        parallel(16,()->f.notes.helpful(2,id,false));assertEquals(1,f.count("TRAVEL_NOTE_HELPFUL"));assertEquals(false,f.notes.detail(id,2L,false).get("helped"));
    }
    @Test void duplicateReportsDoNotResetProcessingOrAutomaticallyHide() throws Exception {
        long id=f.create("신고","2026-10-05");
        var responses=parallel(20,()->f.notes.report(2,id,"FALSE_INFO","원래 설명"));assertEquals(1,responses.stream().filter(Boolean.TRUE::equals).count());
        assertEquals(1,f.count("TRAVEL_NOTE_REPORT"));assertEquals(false,f.notes.detail(id,null,false).get("hidden"));
        assertThrows(SQLException.class,()->f.execute("INSERT INTO TRAVEL_NOTE_REPORT(POST_ID,USER_ID,REASON_CODE) VALUES("+id+",2,'AD')"));
        var report=items(f.notes.reports(3,"OPEN",1)).get(0);long reportId=(Long)report.get("reportId");
        f.notes.moderate(3,id,"REPORT_STATUS",reportId,"RESOLVED","확인 완료");assertFalse(f.notes.report(2,id,"AD","다른 설명"));
        var processed=items(f.notes.reports(3,"RESOLVED",1)).get(0);assertEquals("원래 설명",processed.get("detail"));assertEquals("확인 완료",processed.get("handlerNote"));
        assertTrue(items(f.notes.reports(3,"OPEN",1)).isEmpty());denied(400,()->f.notes.report(1,id,"AD",""));
    }
    @Test void adminRoleIsCheckedInDatabaseAndHiddenPostsHaveNoPublicAccess() throws Exception {
        long id=f.create("숨김 테스트","2026-10-05");
        denied(403,()->f.notes.reports(1,"ALL",1));denied(403,()->f.notes.moderate(2,id,"HIDE",null,"","가짜 관리자"));
        f.notes.moderate(3,id,"HIDE",null,"","개인정보 확인");
        denied(404,()->f.notes.detail(id,null,false));denied(404,()->f.notes.detail(id,1L,false));denied(404,()->f.notes.detail(id,3L,false));
        denied(403,()->f.notes.detail(id,2L,true));denied(401,()->f.notes.detail(id,null,true));
        denied(404,()->f.notes.helpful(2,id,true));denied(404,()->f.notes.report(2,id,"AD",""));denied(404,()->f.notes.delete(1,id));
        assertEquals(0L,f.notes.list(TravelNoteService.query(null,null,null,null),null).get("total"));assertEquals(true,f.notes.detail(id,3L,true).get("hidden"));
        f.notes.moderate(3,id,"RESTORE",null,"","수정 확인");assertEquals(false,f.notes.detail(id,null,false).get("hidden"));
        f.execute("UPDATE APP_USER SET USER_ROLE='USER' WHERE USER_ID=3");assertFalse(f.notes.isAdmin(3L));denied(403,()->f.notes.moderate(3,id,"HIDE",null,"","권한 취소"));
    }
    @Test void inactiveAuthorsAndVotersAreNotExposedOrCounted() throws Exception {
        long id=f.create("노트","2026-10-05");f.notes.helpful(2,id,true);f.execute("UPDATE APP_USER SET IS_ACTIVE=0 WHERE USER_ID=2");
        assertEquals(0L,f.notes.detail(id,null,false).get("helpfulCount"));denied(401,()->f.notes.helpful(2,id,false));
        f.execute("UPDATE APP_USER SET IS_ACTIVE=0 WHERE USER_ID=1");denied(404,()->f.notes.detail(id,null,false));denied(404,()->f.notes.report(3,id,"AD",""));
    }
    private static <T> List<T> parallel(int number,Callable<T> task) throws Exception {
        var pool=Executors.newFixedThreadPool(8);
        try { var calls=new ArrayList<Callable<T>>();for(int i=0;i<number;i++)calls.add(task);var out=new ArrayList<T>();for(var result:pool.invokeAll(calls))out.add(result.get(20,TimeUnit.SECONDS));return out; }
        finally { pool.shutdownNow(); }
    }
}
