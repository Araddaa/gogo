package com.gogo.controller;

import com.gogo.config.*;
import com.gogo.model.User;
import com.gogo.repository.TravelNoteRepository;
import com.gogo.service.TravelNoteService;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.sql.SQLException;
import java.util.Map;

/** ApiFilter supplies JSON encoding, no-store, and session CSRF checks. */
@WebServlet("/api/travel-notes")
public class TravelNoteApiServlet extends HttpServlet {
    private final TravelNoteRepository notes;
    private final TravelNoteService service;
    public TravelNoteApiServlet() { this(new TravelNoteRepository()); }
    public TravelNoteApiServlet(TravelNoteRepository notes) { this.notes=notes;this.service=new TravelNoteService(notes); }
    static User user(HttpServletRequest req) {
        var session=req.getSession(false);return session==null?null:(User)session.getAttribute("user");
    }
    static User requireUser(HttpServletRequest req) {
        var user=user(req);if(user==null)throw new ApiException(401,"로그인 후 이용해 주세요.");return user;
    }
    static TravelNoteService.Query query(HttpServletRequest req) {
        return TravelNoteService.query(req.getParameter("q"),req.getParameter("tag"),req.getParameter("sort"),req.getParameter("page"));
    }
    @Override protected void doGet(HttpServletRequest req,HttpServletResponse resp) throws IOException {
        var user=user(req);Long viewer=user==null?null:user.userId();
        try {
            Object result=switch(java.util.Objects.toString(req.getParameter("action"),"LIST")) {
                case "LIST" -> notes.list(query(req),viewer);
                case "DETAIL" -> notes.detail(TravelNoteService.id(req.getParameter("id")),viewer,false);
                case "PLACES" -> Map.of("items",notes.searchPlaces(req.getParameter("q")));
                case "REPORTS" -> notes.reports(requireUser(req).userId(),java.util.Objects.toString(req.getParameter("status"),"OPEN"),query(req).page());
                default -> throw new ApiException(400,"게시판 요청을 확인해 주세요.");
            };
            resp.getWriter().write(Json.GSON.toJson(result));
        } catch(SQLException e) { ApiFilter.databaseError(resp,e); }
    }
    @Override protected void doPost(HttpServletRequest req,HttpServletResponse resp) throws IOException {
        var user=requireUser(req);
        try { resp.getWriter().write(Json.GSON.toJson(service.submit(user.userId(),Json.body(req)))); }
        catch(TravelNoteService.ValidationException e) {
            resp.setStatus(422);resp.getWriter().write(Json.GSON.toJson(Map.of("message",e.getMessage(),"fields",e.fields)));
        } catch(SQLException e) { ApiFilter.databaseError(resp,e); }
    }
}
