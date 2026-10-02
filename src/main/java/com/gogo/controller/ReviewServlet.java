package com.gogo.controller;

import com.gogo.config.*;
import com.gogo.model.User;
import com.gogo.repository.ReviewRepository;
import com.gogo.service.ReviewService;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.sql.SQLException;
import java.util.Map;

@WebServlet("/api/place-reviews")
public class ReviewServlet extends HttpServlet {
    private final ReviewRepository reviews=new ReviewRepository();
    private static long id(String value){try{long id=Long.parseLong(value);if(id<1)throw new NumberFormatException();return id;}catch(RuntimeException e){throw new ApiException(400,"여행지를 확인해주세요.");}}
    @Override protected void doGet(HttpServletRequest req,HttpServletResponse resp)throws IOException{
        int page;try{page=Integer.parseInt(req.getParameter("page")==null?"0":req.getParameter("page"));if(page<0||page>10000)throw new NumberFormatException();}catch(NumberFormatException e){throw new ApiException(400,"후기 페이지를 확인해주세요.");}
        long placeId=id(req.getParameter("placeId"));String sort=req.getParameter("sort")==null?"latest":req.getParameter("sort");ReviewService.order(sort);
        var session=req.getSession(false);User user=session==null?null:(User)session.getAttribute("user");
        try{Database.initialize();resp.getWriter().write(Json.GSON.toJson(reviews.list(placeId,user==null?null:user.userId(),sort,page)));}catch(SQLException e){ApiFilter.databaseError(resp,e);}
    }
    @Override protected void doPost(HttpServletRequest req,HttpServletResponse resp)throws IOException{
        var session=req.getSession(false);User user=session==null?null:(User)session.getAttribute("user");if(user==null)throw new ApiException(401,"로그인 후 후기를 작성해주세요.");
        var body=Json.body(req);String action=Json.string(body,"action","SAVE");
        // Validate before touching the database. ApiFilter checks the session CSRF token.
        var draft=action.equals("SAVE")?ReviewService.draft(body):null;
        long placeId=Json.positiveId(body,"placeId");long reviewId=0;String reason=null;
        if(action.equals("DELETE")||action.equals("REPORT"))reviewId=Json.positiveId(body,"reviewId");
        if(action.equals("REPORT"))reason=ReviewService.text(body,"reason",1,300);
        if(!java.util.Set.of("SAVE","DELETE","REPORT").contains(action))throw new ApiException(400,"후기 요청을 확인해주세요.");
        try{Database.initialize();switch(action){case "SAVE"->reviews.save(user.userId(),draft);case "DELETE"->reviews.delete(user.userId(),placeId,reviewId);case "REPORT"->reviews.report(user.userId(),placeId,reviewId,reason);}resp.getWriter().write(Json.GSON.toJson(Map.of("ok",true)));}catch(SQLException e){ApiFilter.databaseError(resp,e);}
    }
}
