package com.gogo.controller;

import com.gogo.config.*;
import com.gogo.repository.TravelNoteRepository;
import com.gogo.service.TravelNoteService;
import com.google.gson.*;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.sql.SQLException;
import java.util.*;

@WebServlet(urlPatterns={"/travel-notes","/travel-notes/*"})
public class TravelNoteServlet extends HttpServlet {
    private final TravelNoteRepository notes;
    private final TravelNoteService service;
    public TravelNoteServlet() { this(new TravelNoteRepository()); }
    public TravelNoteServlet(TravelNoteRepository notes) { this.notes=notes;service=new TravelNoteService(notes); }
    private static String path(HttpServletRequest req) { return Objects.toString(req.getPathInfo(),"/"); }
    private void prepare(HttpServletRequest req,HttpServletResponse resp) {
        resp.setContentType("text/html;charset=UTF-8");resp.setHeader("Cache-Control","no-store");
        var session=req.getSession();
        if(session.getAttribute("csrfToken")==null)session.setAttribute("csrfToken",UUID.randomUUID().toString());
        req.setAttribute("csrfToken",session.getAttribute("csrfToken"));req.setAttribute("viewer",TravelNoteApiServlet.user(req));
        req.setAttribute("tags",com.gogo.service.ReviewService.TIP_TAGS);req.setAttribute("reasons",TravelNoteService.REPORT_REASONS);
        req.setAttribute("today",service.today().toString());req.setAttribute("fields",Map.of());
        // Keep valid navigation conditions even when authentication/CSRF fails before rendering.
        var query=TravelNoteService.query(null,null,null,null);
        try { query=TravelNoteApiServlet.query(req); }catch(ApiException ignored) { /* render() still reports invalid GET queries */ }
        req.setAttribute("query",query.values());req.setAttribute("querySuffix",query.parameters(query.page()));
        Object flash=session.getAttribute("travelNoteFlash");session.removeAttribute("travelNoteFlash");req.setAttribute("flash",flash);
    }
    private static void forward(HttpServletRequest req,HttpServletResponse resp,String view) throws ServletException,IOException {
        req.getRequestDispatcher("/WEB-INF/views/travel-note-"+view+".jsp").forward(req,resp);
    }
    private static void failure(HttpServletRequest req,HttpServletResponse resp,int status,String message) throws ServletException,IOException {
        resp.setStatus(status);req.setAttribute("errorMessage",message);forward(req,resp,"error");
    }
    private void render(HttpServletRequest req,HttpServletResponse resp) throws SQLException,ServletException,IOException {
        var query=TravelNoteApiServlet.query(req);req.setAttribute("query",query.values());req.setAttribute("querySuffix",query.parameters(query.page()));
        var user=TravelNoteApiServlet.user(req);Long viewer=user==null?null:user.userId();
        String page=path(req);
        if(Set.of("/new","/edit","/admin","/admin-view").contains(page))TravelNoteApiServlet.requireUser(req);
        req.setAttribute("admin",notes.isAdmin(viewer));
        switch(page) {
            case "/","" -> {
                var result=new com.gogo.repository.TravelTipRepository(notes.connections()).list(query,viewer);req.setAttribute("result",result);
                int current=(Integer)result.get("page");req.setAttribute("prevQuery",query.parameters(current-1));req.setAttribute("nextQuery",query.parameters(current+1));
                forward(req,resp,"list");
            }
            case "/view","/admin-view" -> {
                boolean moderation=page.equals("/admin-view");req.setAttribute("moderation",moderation);
                req.setAttribute("note",notes.detail(TravelNoteService.id(req.getParameter("id")),viewer,moderation));forward(req,resp,"detail");
            }
            case "/new" -> {
                var values=new HashMap<String,Object>();values.put("tags",List.of());values.put("visitDate","");
                if(req.getParameter("placeId")!=null) {
                    var place=notes.place(TravelNoteService.id(req.getParameter("placeId")));values.putAll(place);values.put("placeLabel",place.get("name")+" · "+place.get("region"));
                }
                req.setAttribute("values",values);req.setAttribute("compose",true);forward(req,resp,"review");
            }
            case "/review" -> {
                var values=new HashMap<String,Object>();if(req.getParameter("placeId")!=null){var place=notes.place(TravelNoteService.id(req.getParameter("placeId")));values.putAll(place);values.put("placeLabel",place.get("name")+" · "+place.get("region"));}
                req.setAttribute("values",values);req.setAttribute("compose",false);forward(req,resp,"review");
            }
            case "/edit" -> {
                req.setAttribute("tags",TravelNoteService.TAGS);
                var note=notes.detail(TravelNoteService.id(req.getParameter("id")),viewer,false);
                if(!Boolean.TRUE.equals(note.get("mine")))throw new ApiException(403,"작성자만 수정할 수 있어요.");
                var values=new HashMap<>(note);values.put("tags",((List<?>)note.get("tags")).stream().map(t->((Map<?,?>)t).get("code")).toList());
                values.put("placeLabel",note.get("placeName")+" · "+note.get("regionName"));
                req.setAttribute("values",values);req.setAttribute("action","UPDATE");forward(req,resp,"form");
            }
            case "/admin" -> {
                String state=Objects.toString(req.getParameter("status"),"OPEN");req.setAttribute("reportStatus",state);
                req.setAttribute("result",notes.reports(user.userId(),state,query.page()));forward(req,resp,"admin");
            }
            default -> throw new ApiException(404,"페이지를 찾을 수 없어요.");
        }
    }
    @Override protected void doGet(HttpServletRequest req,HttpServletResponse resp) throws ServletException,IOException {
        req.setCharacterEncoding("UTF-8");prepare(req,resp);
        try { render(req,resp); }
        catch(ApiException e) { failure(req,resp,e.status,e.getMessage()); }
        catch(TravelNoteService.ValidationException e) { failure(req,resp,422,e.getMessage()); }
        catch(SQLException e) { failure(req,resp,503,"게시판을 불러올 수 없어요. DB 연결 및 게시판 마이그레이션 적용 여부를 확인해 주세요."); }
    }
    private static JsonObject body(HttpServletRequest req) {
        var body=new JsonObject();
        for(String key:List.of("action","title","visitDate","warning","tip","reason","detail","operation","status","moderatorNote"))body.addProperty(key,Objects.toString(req.getParameter(key),""));
        for(String key:List.of("placeId","postId","reportId")) {
            String raw=req.getParameter(key);try { body.addProperty(key,Long.parseLong(raw)); }catch(RuntimeException e) { body.addProperty(key,Objects.toString(raw,"")); }
        }
        body.addProperty("helpful","true".equals(req.getParameter("helpful")));
        var tags=new JsonArray();var selected=req.getParameterValues("tags");if(selected!=null)for(String tag:selected)tags.add(tag);body.add("tags",tags);return body;
    }
    private static void formError(HttpServletRequest req,HttpServletResponse resp,int status,String message,Map<String,String> errors) throws ServletException,IOException {
        req.setAttribute("tags",TravelNoteService.TAGS);
        var values=new HashMap<String,Object>();
        for(String key:List.of("placeId","postId","placeLabel","title","visitDate","warning","tip"))values.put(key,Objects.toString(req.getParameter(key),""));
        values.put("tags",req.getParameterValues("tags")==null?List.of():Arrays.asList(req.getParameterValues("tags")));
        req.setAttribute("values",values);req.setAttribute("fields",errors);req.setAttribute("formMessage",message);req.setAttribute("action",req.getParameter("action"));resp.setStatus(status);forward(req,resp,"form");
    }
    @Override protected void doPost(HttpServletRequest req,HttpServletResponse resp) throws ServletException,IOException {
        req.setCharacterEncoding("UTF-8");prepare(req,resp);boolean saving=Set.of("CREATE","UPDATE").contains(Objects.toString(req.getParameter("action"),""));
        try {
            var user=TravelNoteApiServlet.requireUser(req);var session=req.getSession(false);
            if(!Objects.equals(session.getAttribute("csrfToken"),req.getParameter("_csrf")))throw new ApiException(403,"세션이 만료됐어요. 새로고침 후 다시 시도해 주세요.");
            if(!"/action".equals(path(req)))throw new ApiException(404,"페이지를 찾을 수 없어요.");
            var query=TravelNoteApiServlet.query(req);req.setAttribute("query",query.values());req.setAttribute("querySuffix",query.parameters(query.page()));
            var result=service.submit(user.userId(),body(req));String action=req.getParameter("action");
            String target;
            if(action.equals("DELETE"))target="?"+query.parameters(query.page());
            else if(action.equals("MODERATE"))target="/admin?status=ALL";
            else target="/view?id="+(saving?result.get("postId"):TravelNoteService.id(req.getParameter("postId")))+"&"+query.parameters(query.page());
            session.setAttribute("travelNoteFlash",action.equals("REPORT")?(Boolean.TRUE.equals(result.get("created"))?"신고를 접수했어요. 관리자가 확인합니다.":"이미 신고한 글이에요."):"변경 사항을 저장했어요.");
            resp.setStatus(303);resp.setHeader("Location",req.getContextPath()+"/travel-notes"+target);
        } catch(TravelNoteService.ValidationException e) {
            if(saving)formError(req,resp,422,e.getMessage(),e.fields);else failure(req,resp,422,e.getMessage());
        } catch(ApiException e) {
            // Render only submitted values; never reload another author's data on a failed write.
            if(saving)formError(req,resp,e.status,e.getMessage(),Map.of());else failure(req,resp,e.status,e.getMessage());
        } catch(SQLException e) {
            if(saving)formError(req,resp,503,"저장하지 못했어요. 입력값은 유지됩니다. 잠시 후 다시 시도해 주세요.",Map.of());
            else failure(req,resp,503,"저장하지 못했어요. 잠시 후 다시 시도해 주세요.");
        }
    }
}
