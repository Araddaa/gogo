package com.gogo.controller;

import com.gogo.config.*;
import com.gogo.ai.*;
import com.gogo.model.User;
import com.gogo.repository.TravelNoteFixture;
import com.google.gson.*;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.*;
import org.eclipse.jetty.server.*;
import org.eclipse.jetty.ee10.servlet.ServletHolder;
import org.eclipse.jetty.ee10.webapp.*;
import org.eclipse.jetty.ee10.apache.jsp.JettyJasperInitializer;
import org.junit.jupiter.api.*;
import java.io.IOException;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Real Servlet/filter/JSP requests using only an injected H2 database. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TravelNoteHttpTest {
    TravelNoteFixture f;
    Server server;
    String base;
    @BeforeAll void start() throws Exception {
        f=new TravelNoteFixture();server=new Server();var connector=new ServerConnector(server);connector.setHost("127.0.0.1");connector.setPort(0);server.addConnector(connector);
        f.create("기본 노트","2026-10-01");
        var app=new WebAppContext();app.setContextPath("/gogo");app.setWar("src/main/webapp");app.setParentLoaderPriority(true);
        app.setClassLoader(getClass().getClassLoader());
        app.setDescriptor(Path.of("src/test/resources/travel-notes-web.xml").toAbsolutePath().toString());
        app.setDefaultsDescriptor(Path.of("src/test/resources/travel-notes-web.xml").toAbsolutePath().toString());
        app.setTempDirectory(Files.createTempDirectory("gogo-notes-jsp-").toFile());
        app.setConfigurations(new Configuration[]{new WebInfConfiguration(),new WebXmlConfiguration(),new MetaInfConfiguration(),new FragmentConfiguration(),new JettyWebXmlConfiguration()});
        app.setAttribute("org.eclipse.jetty.server.webapp.ContainerIncludeJarPattern",".*/jakarta\\.servlet\\.jsp\\.jstl-.*\\.jar$");
        app.addServletContainerInitializer(new JettyJasperInitializer());
        app.addServlet(new ServletHolder(new org.eclipse.jetty.ee10.jsp.JettyJspServlet()),"*.jsp");
        app.addServlet(new ServletHolder(new org.eclipse.jetty.ee10.servlet.DefaultServlet()),"/");
        var pages=new ServletHolder(new TravelNoteServlet(f.notes));app.addServlet(pages,"/travel-notes/*");
        app.addServlet(new ServletHolder(new TravelNoteApiServlet(f.notes)),"/api/travel-notes");
        var mascot=new MascotSlmService(()->Map.of(),(e,i,d)->{throw new AssertionError("No model needed for public note summaries");},new MascotNoteSummary(f.notes));
        app.addServlet(new ServletHolder(new MascotServlet(mascot)),"/api/mascot/chat");
        app.addServlet(new ServletHolder(new AuthServlet()),"/api/session"); // GET uses the existing session/CSRF behavior only.
        app.addServlet(new ServletHolder(new TravelServlet()),"/api/marble-race");
        app.addServlet(new ServletHolder(new HomeServlet()),"/home");
        app.addFilter(ApiFilter.class,"/api/*",EnumSet.of(DispatcherType.REQUEST));
        app.addServlet(new ServletHolder(new HttpServlet() {
            @Override protected void doGet(HttpServletRequest req,HttpServletResponse resp) throws IOException {
                // Only this isolated test webapp has this endpoint; it never exists in production.
                long id=Long.parseLong(req.getParameter("id"));var session=req.getSession();session.setAttribute("csrfToken","test-csrf");
                session.setAttribute("user",new User(id,"test","<img src=x onerror=alert(1)>"));resp.getWriter().write("ok");
            }
        }),"/test-session");
        server.setHandler(app);server.start();assertTrue(app.isAvailable(),()->String.valueOf(app.getUnavailableException()));base="http://127.0.0.1:"+connector.getLocalPort()+"/gogo";
    }
    @AfterAll void stop() throws Exception { if(server!=null)server.stop();if(f!=null)f.close(); }
    HttpClient client() { return HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).connectTimeout(Duration.ofSeconds(5)).build(); }
    HttpResponse<String> get(HttpClient c,String path) throws Exception { return c.send(HttpRequest.newBuilder(URI.create(base+path)).timeout(Duration.ofSeconds(20)).GET().build(),HttpResponse.BodyHandlers.ofString()); }
    HttpClient login(long id) throws Exception { var c=client();assertEquals(200,get(c,"/test-session?id="+id).statusCode());return c; }
    HttpResponse<String> post(HttpClient c,JsonObject body,String csrf) throws Exception {
        var builder=HttpRequest.newBuilder(URI.create(base+"/api/travel-notes")).timeout(Duration.ofSeconds(20)).header("Content-Type","application/json");
        if(csrf!=null)builder.header("X-CSRF-Token",csrf);
        return c.send(builder.POST(HttpRequest.BodyPublishers.ofString(body.toString())).build(),HttpResponse.BodyHandlers.ofString());
    }
    static JsonObject action(String action,long id) { var body=new JsonObject();body.addProperty("action",action);body.addProperty("postId",id);return body; }
    @Test void sharedHeaderCompilesOnHomeAndEscapesAccountName() throws Exception {
        for(var c:List.of(client(),login(1))) {
            var response=get(c,"/home");assertEquals(200,response.statusCode(),response.body());
            String html=response.body();
            assertTrue(html.contains("data-nav-section=\"notes\""));
            assertTrue(html.contains("id=\"profile-button\""));
            assertFalse(html.contains("<img src=x onerror=alert(1)>"));
        }
        assertTrue(get(client(),"/home").body().contains("aria-label=\"로그인\""));
        assertTrue(get(login(1),"/home").body().contains("&lt;img src=x onerror=alert(1)&gt;님"));
    }
    @Test void sharedLayoutPreservesKoreanOnEveryBoardPage() throws Exception {
        long id=f.create("한글 표시 확인","2026-10-01");var owner=login(1);var admin=login(3);
        for(String path:List.of("/travel-notes/","/travel-notes/view?id="+id,"/travel-notes/new","/travel-notes/edit?id="+id,"/travel-notes/admin","/travel-notes/admin-view?id="+id,"/travel-notes/missing")) {
            var response=get(path.contains("/admin")?admin:owner,path);
            assertEquals(path.endsWith("/missing")?404:200,response.statusCode(),path);
            assertTrue(response.headers().firstValue("Content-Type").orElse("").toLowerCase(Locale.ROOT).contains("charset=utf-8"),path);
            String html=response.body();
            for(String text:List.of("본문으로 바로가기","감감 시작 화면","주 메뉴","여행 발견하기","나의 보관함","여행 팁 모아보기","우연히 만나서, 오래 기억할 여행."))assertTrue(html.contains(text),path+" missing UTF-8 layout text: "+text);
            assertFalse(html.contains(new String("여행".getBytes(StandardCharsets.UTF_8),StandardCharsets.ISO_8859_1)),path);
        }
        assertTrue(get(client(),"/travel-notes/new").body().contains(">로그인</a>"));
    }
    @Test void anonymousAndCsrfProtectionRunBeforeWrites() throws Exception {
        var anon=client();var session=JsonParser.parseString(get(anon,"/api/session").body()).getAsJsonObject();
        assertEquals(401,post(anon,f.draft("匿名","2026-10-01"),session.get("csrfToken").getAsString()).statusCode());
        assertEquals(401,get(anon,"/travel-notes/new").statusCode());
        var c=login(1);assertEquals(403,post(c,f.draft("CSRF","2026-10-01"),null).statusCode());assertEquals(403,post(c,f.draft("CSRF","2026-10-01"),"wrong").statusCode());
    }
    @Test void existingSessionAndCatalogRemainCompatible() throws Exception {
        var c=login(1);var session=JsonParser.parseString(get(c,"/api/session").body()).getAsJsonObject();assertEquals(1,session.getAsJsonObject("user").get("userId").getAsLong());assertEquals("test-csrf",session.get("csrfToken").getAsString());
        var search=get(c,"/api/travel-notes?action=PLACES&q="+URLEncoder.encode("경복궁",StandardCharsets.UTF_8));assertEquals(200,search.statusCode());assertTrue(search.body().contains("경복궁"));
        var editor=get(c,"/travel-notes/new?placeId=100");assertEquals(200,editor.statusCode());assertTrue(editor.body().contains("경복궁"));assertTrue(editor.body().contains("id=\"tn-review-host\""));assertTrue(editor.body().contains("후기와 여행 팁"));
    }
    @Test void marbleCandidatesRequireCsrfBeforeDatabaseAccess()throws Exception{
        var c=client();get(c,"/api/session");
        var request=HttpRequest.newBuilder(URI.create(base+"/api/marble-race")).header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString("{}"));
        assertEquals(403,c.send(request.build(),HttpResponse.BodyHandlers.ofString()).statusCode());
        assertEquals(403,c.send(request.header("X-CSRF-Token","wrong").build(),HttpResponse.BodyHandlers.ofString()).statusCode());
    }
    @Test void mascotSummaryUsesRealCsrfAndPublicEvidenceWithoutLogin()throws Exception{
        var c=client();String token=JsonParser.parseString(get(c,"/api/session").body()).getAsJsonObject().get("csrfToken").getAsString();
        String body="{\"message\":\"경복궁 방문 전 주의사항 알려줘\",\"action\":\"NOTE_SUMMARY\",\"placeId\":100}";
        var request=HttpRequest.newBuilder(URI.create(base+"/api/mascot/chat")).header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(body));
        assertEquals(403,c.send(request.build(),HttpResponse.BodyHandlers.ofString()).statusCode());
        var response=c.send(request.header("X-CSRF-Token",token).build(),HttpResponse.BodyHandlers.ofString());assertEquals(200,response.statusCode());
        var summary=JsonParser.parseString(response.body()).getAsJsonObject();assertEquals("VERIFIED_NOTE_SUMMARY",summary.get("fallbackReason").getAsString());
        assertTrue(summary.getAsJsonObject("noteSummary").getAsJsonArray("sources").size()>0);
        long post=summary.getAsJsonObject("noteSummary").getAsJsonArray("sources").get(0).getAsJsonObject().get("postId").getAsLong();
        var detail=get(c,"/travel-notes/view?id="+post);assertEquals(200,detail.statusCode());assertTrue(detail.body().contains("data-mascot-notes"));
        assertTrue(detail.body().contains("주의사항 요약받기"));
    }
    @Test void jspEscapesStoredHtmlAndAllViewsCompile() throws Exception {
        String attack="<script>alert(1)</script>";var body=f.draft(attack,"2026-10-01");body.addProperty("warning",attack);body.addProperty("tip","<img src=x onerror=alert(1)>");
        var owner=login(1);var saved=post(owner,body,"test-csrf");assertEquals(200,saved.statusCode());long id=JsonParser.parseString(saved.body()).getAsJsonObject().get("postId").getAsLong();
        for(String path:List.of("/travel-notes/?q="+URLEncoder.encode(attack,StandardCharsets.UTF_8),"/travel-notes/view?id="+id,"/travel-notes/edit?id="+id)) {
            var view=get(owner,path);assertEquals(200,view.statusCode(),view.body());assertFalse(view.body().contains(attack));assertTrue(view.body().contains("&lt;script&gt;alert(1)&lt;/script&gt;"));assertFalse(view.body().contains("<img src=x"));
        }
        var reporter=login(2);var report=action("REPORT",id);report.addProperty("reason","PRIVACY");report.addProperty("detail",attack);assertEquals(200,post(reporter,report,"test-csrf").statusCode());
        var admin=get(login(3),"/travel-notes/admin?status=ALL");assertEquals(200,admin.statusCode(),admin.body());assertFalse(admin.body().contains(attack));assertTrue(admin.body().contains("&lt;script&gt;"));
        assertEquals(200,get(login(3),"/travel-notes/admin-view?id="+id).statusCode());
    }
    @Test void apiRejectsOtherAuthorsAndInvalidDatesWithFieldErrors() throws Exception {
        long id=f.create("수정 권한 테스트","2026-10-01");var other=login(2);var body=f.draft("다른 사람 수정","2026-10-01");body.addProperty("action","UPDATE");body.addProperty("postId",id);
        assertEquals(403,post(other,body,"test-csrf").statusCode());assertEquals(403,get(other,"/travel-notes/edit?id="+id).statusCode());assertEquals(403,post(other,action("DELETE",id),"test-csrf").statusCode());
        var invalid=f.draft("날짜 오류","2999-01-01");var response=post(login(1),invalid,"test-csrf");assertEquals(422,response.statusCode());assertTrue(JsonParser.parseString(response.body()).getAsJsonObject().getAsJsonObject("fields").has("visitDate"));
    }
    @Test void nonJavascriptFormKeepsInputAndFieldErrors() throws Exception {
        var c=login(1);String title="보존 <b>제목</b>";
        String fields="_csrf=test-csrf&action=CREATE&placeId=100&placeLabel="+URLEncoder.encode("경복궁",StandardCharsets.UTF_8)+"&title="+URLEncoder.encode(title,StandardCharsets.UTF_8)+"&visitDate=2999-01-01&warning="+URLEncoder.encode("내용",StandardCharsets.UTF_8)+"&tip="+URLEncoder.encode("해결",StandardCharsets.UTF_8)+"&tags=WAIT";
        var response=c.send(HttpRequest.newBuilder(URI.create(base+"/travel-notes/action")).header("Content-Type","application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString(fields)).build(),HttpResponse.BodyHandlers.ofString());
        assertEquals(422,response.statusCode(),response.body());assertTrue(response.body().contains("보존 &lt;b&gt;제목&lt;/b&gt;"));assertTrue(response.body().contains("data-error=\"visitDate\""));assertTrue(response.body().contains("미래 날짜"));
        var badCsrf=c.send(HttpRequest.newBuilder(URI.create(base+"/travel-notes/action")).header("Content-Type","application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString(fields.replace("_csrf=test-csrf","_csrf=wrong"))).build(),HttpResponse.BodyHandlers.ofString());
        assertEquals(403,badCsrf.statusCode());assertTrue(badCsrf.body().contains("보존 &lt;b&gt;제목&lt;/b&gt;"));assertTrue(badCsrf.body().contains("name=\"sort\" value=\"latest\""));
    }
    @Test void hiddenPostsAreDeniedEvenThroughDirectUrls() throws Exception {
        long id=f.create("관리 숨김","2026-10-01");f.notes.moderate(3,id,"HIDE",null,"","확인 중");
        var anon=client();assertEquals(404,get(anon,"/travel-notes/view?id="+id).statusCode());assertEquals(404,get(anon,"/api/travel-notes?action=DETAIL&id="+id).statusCode());
        assertEquals(403,get(login(2),"/travel-notes/admin").statusCode());assertEquals(200,get(login(3),"/travel-notes/admin-view?id="+id).statusCode());
    }
    @Test void noMatchesAndPagerPreserveEncodedSearchConditions() throws Exception {
        var c=client();var empty=get(c,"/travel-notes/?q="+URLEncoder.encode("없는검색어xyz",StandardCharsets.UTF_8));assertEquals(200,empty.statusCode());assertTrue(empty.body().contains("검색 조건에 맞는 팁이 없어요."));
        for(int i=0;i<11;i++)f.create("페이지 유지 & "+i,"2026-10-01");
        var page=get(c,"/travel-notes/?q="+URLEncoder.encode("페이지 유지 &",StandardCharsets.UTF_8)+"&tag=WAIT&sort=visited");assertEquals(200,page.statusCode());assertTrue(page.body().contains("tag=WAIT&amp;sort=visited&amp;page=2"));assertTrue(page.body().contains("%26"));
    }
    @Test void combinedFeedRendersReviewTipsAndLegacyWithoutInventedRatings()throws Exception{
        var draft=com.gogo.service.ReviewService.draft(JsonParser.parseString("{\"placeId\":100,\"rating\":5,\"title\":\"사진 팁 HTTP\",\"content\":\"좋은 경험\",\"tip\":{\"content\":\"<script>안전한 텍스트</script>\",\"tags\":[\"PHOTO\"]}}").getAsJsonObject());
        new com.gogo.repository.ReviewRepository(f::open).save(2,draft,List.of(),List.of(new byte[]{1},new byte[]{2}));
        var response=get(client(),"/travel-notes/?tag=PHOTO");assertEquals(200,response.statusCode(),response.body());assertTrue(response.body().contains("후기 속 팁"));assertTrue(response.body().contains("review?placeId=100"));assertTrue(response.body().contains("&lt;script&gt;안전한 텍스트&lt;/script&gt;"));assertFalse(response.body().contains("<script>안전한 텍스트"));
        assertEquals(200,get(client(),"/travel-notes/review?placeId=100").statusCode());
        assertTrue(response.body().contains("/review-photos/"));assertTrue(response.body().contains("후기 사진 · 2장"));assertTrue(response.body().contains("loading=\"lazy\""));
    }
}
