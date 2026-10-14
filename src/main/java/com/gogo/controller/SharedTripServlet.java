package com.gogo.controller;
import com.gogo.config.*;
import com.gogo.model.User;
import com.gogo.repository.*;
import com.gogo.service.*;
import com.gogo.realtime.SharedTripEndpoint;
import jakarta.servlet.*;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.sql.SQLException;
import java.util.Map;
@WebServlet(urlPatterns={"/shared-trip","/api/shared-trips","/api/shared-trip-paths"})
public class SharedTripServlet extends HttpServlet {
    private final SharedTripRepository rooms=new SharedTripRepository();
    private final SharedTripGeometryService geometry=new SharedTripGeometryService();
    private User user(HttpServletRequest req){var session=req.getSession(false);User u=session==null?null:(User)session.getAttribute("user");if(u==null)throw new ApiException(401,"로그인 후 공유 여행에 참여해주세요.");return u;}
    @Override protected void doGet(HttpServletRequest req,HttpServletResponse resp)throws IOException,ServletException{
        if(req.getServletPath().equals("/shared-trip")){req.getRequestDispatcher("/WEB-INF/views/shared-trip.jsp").forward(req,resp);return;}
        if(req.getServletPath().equals("/api/shared-trip-paths")){User u=user(req);try{Database.initialize();String id=SharedTripService.room(req.getParameter("room"));var room=rooms.view(id,u.userId());long revision=((Number)room.get("revision")).longValue();var paths=geometry.paths((com.google.gson.JsonObject)room.get("state"),revision);var latest=rooms.view(id,u.userId());if(((Number)latest.get("revision")).longValue()!=revision)throw new ApiException(409,"일정이 변경됐어요. 최신 경로를 다시 조회해주세요.");resp.getWriter().write(Json.GSON.toJson(paths));}catch(SQLException e){ApiFilter.databaseError(resp,e);}return;}
        User u=user(req);try{Database.initialize();if(req.getParameter("room")==null){resp.getWriter().write(Json.GSON.toJson(Map.of("items",rooms.activeRooms(u.userId()))));return;}String id=SharedTripService.room(req.getParameter("room"));resp.getWriter().write(Json.GSON.toJson(rooms.view(id,u.userId())));}catch(SQLException e){ApiFilter.databaseError(resp,e);}
    }
    @Override protected void doPost(HttpServletRequest req,HttpServletResponse resp)throws IOException{
        // Mutations must pass /api/* CSRF protection; the page URL only serves GET.
        if(!req.getServletPath().equals("/api/shared-trips")){resp.sendError(405);return;}
        User u=user(req);var body=Json.body(req);String action=Json.string(body,"action","");
        if(body.has("fromRoute")&&(!body.get("fromRoute").isJsonPrimitive()||!body.get("fromRoute").getAsJsonPrimitive().isBoolean()))throw new ApiException(400,"동선 가져오기 선택을 확인해주세요.");
        try{Database.initialize();
            if(action.equals("CREATE")){var seed=SharedTripService.initial();if(body.has("fromRoute")&&body.get("fromRoute").getAsBoolean()){Object source=req.getSession().getAttribute("sharedTripSeed");if(!(source instanceof com.google.gson.JsonObject))throw new ApiException(409,"동선 화면을 새로고침한 후 다시 만들어주세요.");seed=((com.google.gson.JsonObject)source).deepCopy();}String id=rooms.create(u.userId(),seed);resp.getWriter().write(Json.GSON.toJson(Map.of("roomId",id)));return;}
            String id=SharedTripService.room(Json.string(body,"room",""));
            if(action.equals("REMOVE_ARCHIVE")){rooms.removeArchive(id,u.userId());resp.getWriter().write(Json.GSON.toJson(Map.of("ok",true)));return;}
            if(action.equals("CLOSE")||action.equals("LEAVE")){boolean ending=action.equals("CLOSE");rooms.depart(id,u.userId(),ending);SharedTripEndpoint.accessEnded(id,ending?null:u.userId(),ending?"방장이 공유 여행방을 종료했어요.":"공유 여행방에서 나갔어요.");if(!ending)SharedTripEndpoint.changed(id,u.nickname()+"님이 방에서 나갔어요.");resp.getWriter().write(Json.GSON.toJson(Map.of("ok",true)));return;}
            if(action.equals("JOIN")){rooms.join(id,u.userId(),Json.string(body,"editToken",""));SharedTripEndpoint.changed(id,u.nickname()+"님이 참여했어요.");}
            else{long revision;try{revision=body.get("revision").getAsBigDecimal().longValueExact();if(revision<0)throw new IllegalArgumentException();}catch(RuntimeException e){throw new ApiException(400,"일정 버전을 확인해주세요.");}
                if(action.equals("LODGING")) {
                    var lodging = RouteLodgings.offered(req.getSession(), Json.string(body,"contentId",""));
                    rooms.change(id,u.userId(),revision,body,lodging);
                    SharedTripEndpoint.changed(id,u.nickname()+"님이 숙소를 변경했어요.");
                    resp.getWriter().write(Json.GSON.toJson(rooms.view(id,u.userId())));return;
                }
                com.google.gson.JsonObject place=null;
                if(action.equals("AUTO_FILL")){
                    var current=rooms.get(id,u.userId());SharedTripService.requireOpen(current.state());
                    if(!SharedTripService.editable(current.role()))throw new ApiException(403,"편집 권한이 필요해요.");
                    if(current.revision()!=revision)throw new ApiException(409,"일정이 바뀌었어요. 최신 일정을 확인해주세요.");
                    // Compute outside the database lock; change() rechecks permissions and revision atomically.
                    place=SharedTripFillService.fill(current.state(),new TravelRepository().places());
                }
                if(action.equals("ADD")||action.equals("PROPOSE")){long placeId=Json.positiveId(body,"placeId");var p=new TravelRepository().places().stream().filter(candidate->candidate.placeId()==placeId).findFirst().orElseThrow(()->new ApiException(404,"등록된 여행지를 찾을 수 없어요."));place=RoutePlaceService.candidate(p);}
                rooms.change(id,u.userId(),revision,body,place);SharedTripEndpoint.changed(id,u.nickname()+"님이 "+(action.equals("ROLE")?"참여자 권한을 변경했어요.":action.equals("ROTATE")?"편집 링크를 재발급했어요.":action.equals("VOTE")?"여행지 투표에 참여했어요.":action.equals("DECIDE")?"여행지 확정 상태를 변경했어요.":"여행 일정을 수정했어요."));}
            resp.getWriter().write(Json.GSON.toJson(rooms.view(id,u.userId())));
        }catch(SQLException e){ApiFilter.databaseError(resp,e);}
    }
}
