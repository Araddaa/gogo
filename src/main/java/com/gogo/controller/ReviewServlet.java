package com.gogo.controller;

import com.gogo.config.*;
import com.gogo.model.User;
import com.gogo.repository.ReviewRepository;
import com.gogo.service.ReviewService;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.annotation.MultipartConfig;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.sql.SQLException;
import java.util.Map;

@WebServlet("/api/place-reviews")
@MultipartConfig(maxFileSize=2097152,maxRequestSize=7340032,fileSizeThreshold=0)
public class ReviewServlet extends HttpServlet {
    private final ReviewRepository reviews=new ReviewRepository();
    private static long id(String value){try{long id=Long.parseLong(value);if(id<1)throw new NumberFormatException();return id;}catch(RuntimeException e){throw new ApiException(400,"여행지를 확인해주세요.");}}
    @Override protected void doGet(HttpServletRequest req,HttpServletResponse resp)throws IOException{
        int page;try{page=Integer.parseInt(req.getParameter("page")==null?"0":req.getParameter("page"));if(page<0||page>10000)throw new NumberFormatException();}catch(NumberFormatException e){throw new ApiException(400,"후기 페이지를 확인해주세요.");}
        long placeId=id(req.getParameter("placeId"));String sort=req.getParameter("sort")==null?"latest":req.getParameter("sort");ReviewService.order(sort);
        var session=req.getSession(false);User user=session==null?null:(User)session.getAttribute("user");
        try{Database.initialize();resp.getWriter().write(Json.GSON.toJson(reviews.list(placeId,user==null?null:user.userId(),sort,page,"tips".equals(req.getParameter("filter")))));}catch(SQLException e){ApiFilter.databaseError(resp,e);}
    }
    @Override protected void doPost(HttpServletRequest req,HttpServletResponse resp)throws IOException{
        var session=req.getSession(false);User user=session==null?null:(User)session.getAttribute("user");if(user==null)throw new ApiException(401,"로그인 후 후기를 작성해주세요.");
        boolean multipart=req.getContentType()!=null&&req.getContentType().toLowerCase(java.util.Locale.ROOT).startsWith("multipart/form-data");
        com.google.gson.JsonObject body;var uploads=new java.util.ArrayList<byte[]>();java.util.List<Long> keep=null;
        if(multipart){
            try{
                var part=req.getPart("body");if(part==null||part.getSize()>16384)throw new ApiException(400,"후기 내용을 확인해주세요.");
                try(var in=part.getInputStream()){body=com.google.gson.JsonParser.parseString(new String(in.readNBytes(16385),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();}
                keep=new java.util.ArrayList<>();if(!body.has("keepPhotoIds")||!body.get("keepPhotoIds").isJsonArray()||body.getAsJsonArray("keepPhotoIds").size()>3)throw new ApiException(400,"사진 선택을 확인해주세요.");
                for(var id:body.getAsJsonArray("keepPhotoIds")){var holder=new com.google.gson.JsonObject();holder.add("id",id);keep.add(Json.positiveId(holder,"id"));}
                for(var photo:req.getParts())if(photo.getName().equals("photos")&&photo.getSize()>0){if(keep.size()+uploads.size()>=3)throw new ApiException(400,"사진은 최대 3장까지 첨부할 수 있어요.");try(var in=photo.getInputStream()){uploads.add(com.gogo.service.ReviewPhotos.normalize(in.readNBytes(2097153)));}}
            }catch(IllegalStateException e){throw new ApiException(413,"사진은 한 장당 2MB, 최대 3장까지 첨부해주세요.");}
            catch(jakarta.servlet.ServletException|com.google.gson.JsonParseException|UnsupportedOperationException e){throw new ApiException(400,"사진 첨부 요청을 확인해주세요.");}
        }else body=Json.body(req);
        String action=Json.string(body,"action","SAVE");
        if(multipart&&!action.equals("SAVE"))throw new ApiException(400,"사진은 후기 저장 시에만 첨부할 수 있어요.");
        // Validate before touching the database. ApiFilter checks the session CSRF token.
        var draft=action.equals("SAVE")?ReviewService.draft(body):null;
        long placeId=Json.positiveId(body,"placeId");long reviewId=0;String reason=null;
        if(action.equals("DELETE")||action.equals("REPORT"))reviewId=Json.positiveId(body,"reviewId");
        if(action.equals("REPORT"))reason=ReviewService.text(body,"reason",1,300);
        if(!java.util.Set.of("SAVE","DELETE","REPORT").contains(action))throw new ApiException(400,"후기 요청을 확인해주세요.");
        try{Database.initialize();switch(action){case "SAVE"->reviews.save(user.userId(),draft,keep,uploads);case "DELETE"->reviews.delete(user.userId(),placeId,reviewId);case "REPORT"->reviews.report(user.userId(),placeId,reviewId,reason);}resp.getWriter().write(Json.GSON.toJson(Map.of("ok",true)));}catch(SQLException e){ApiFilter.databaseError(resp,e);}
    }
}
