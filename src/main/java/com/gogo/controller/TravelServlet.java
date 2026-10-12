package com.gogo.controller;

import com.gogo.config.*;
import com.gogo.model.User;
import com.gogo.repository.*;
import com.gogo.service.*;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.security.SecureRandom;
import java.sql.SQLException;
import java.util.*;

@WebServlet(urlPatterns={"/api/catalog","/api/preferences","/api/roulette","/api/slot","/api/marble-race","/api/recommendations","/api/saved-recommendations","/api/mypage"})
public class TravelServlet extends HttpServlet {
    private final SecureRandom random=new SecureRandom();
    private final TravelRepository travel=new TravelRepository();
    private final SavedRepository saved=new SavedRepository();
    private final UserRepository users=new UserRepository();
    private final RecommendationService recommendation=new RecommendationService();
    @Override protected void doGet(HttpServletRequest req,HttpServletResponse resp)throws IOException{
        try{
            Database.initialize();Object result;
            if(req.getServletPath().equals("/api/catalog")){var places=travel.places();result=Map.of("regions",travel.regions(places),"provinces",travel.provinces(places),"districts",recommendation.districts(places),"themes",TravelRules.LABELS,"placeCount",places.size(),"cards",TravelRules.CARDS);}
            else if(req.getServletPath().equals("/api/saved-recommendations")){User user=requireUser(req);Long id=null;if(req.getParameter("savedId")!=null){try{id=Long.parseLong(req.getParameter("savedId"));if(id<1)throw new NumberFormatException();}catch(NumberFormatException e){throw new ApiException(400,"보관 항목을 확인해 주세요.");}}
                var items=saved.list(user.userId(),id);
                var placeIds=items.stream().map(entry->((com.google.gson.JsonObject)entry.get("snapshot")).getAsJsonArray("candidates").get(0).getAsJsonObject().get("placeId").getAsLong()).toList();
                var summaries=new ReviewRepository().summaries(placeIds,user.userId());
                var enriched=new ArrayList<Map<String,Object>>();
                for(int i=0;i<items.size();i++){var entry=new LinkedHashMap<String,Object>(items.get(i));entry.put("reviewStats",summaries.getOrDefault(placeIds.get(i),new ReviewRepository.Summary(0,null,false)));enriched.add(entry);}result=enriched;
            }
            else if(req.getServletPath().equals("/api/mypage")){
                User user=requireUser(req);
                var details=users.profileDetails(user.userId());
                var stats=saved.stats(user.userId());
                Map<String,Object> profile=new LinkedHashMap<>();
                profile.put("user",user);
                profile.put("preferences",users.preferences(user.userId()));
                profile.put("mbtiType",details.mbtiTypeCode());
                profile.put("travelStyleCode",details.travelStyleCode());
                profile.put("transportCode",details.transportCode());
                profile.put("savedCount",stats.savedCount());
                profile.put("visitedCount",stats.visitedCount());
                result=profile;
            }
            else throw new ApiException(405,"지원하지 않는 요청 방식입니다.");
            resp.getWriter().write(Json.GSON.toJson(result));
        }catch(SQLException e){ApiFilter.databaseError(resp,e);}
    }
    @Override protected void doPost(HttpServletRequest req,HttpServletResponse resp)throws IOException{
        var body=Json.body(req);var session=req.getSession();
        try{
            Database.initialize();Object result;
            switch(req.getServletPath()){
                case "/api/preferences" -> {
                    var preference=TravelRules.preferences(Json.object(body,"preferences"));
                    var condition=body.has("tripCondition")?TravelRules.tripCondition(Json.object(body,"tripCondition")):null;
                    String style=Json.string(body,"travelStyleCode",null),transport=Json.string(body,"transportCode",null);
                    if(style!=null&&!Set.of("BUSY","BALANCED","RELAXED").contains(style))throw new ApiException(400,"여행 스타일을 확인해 주세요.");
                    if(transport!=null&&!Set.of("PUBLIC","CAR","RENTAL","ANY").contains(transport))throw new ApiException(400,"이동 방식을 확인해 주세요.");
                    User user=(User)session.getAttribute("user");
                    if(user!=null)users.savePreferences(user.userId(),preference,(String)session.getAttribute("mbtiType"),style,transport);
                    session.setAttribute("sessionPreference",preference);
                    if(condition!=null)session.setAttribute("tripCondition",condition);
                    result=Map.of("preferences",preference,"persisted",user!=null);
                }
                case "/api/roulette" -> result=recommendation.spin(body,session);
                case "/api/slot" -> {var spin=SlotMachine.spin(body,random);session.setAttribute(SlotMachine.SESSION,spin);result=spin.payload();}
                case "/api/marble-race" -> result=recommendation.marbleRace(body,session);
                case "/api/recommendations" -> result=recommendation.recommend(body,session);
                case "/api/saved-recommendations" -> {
                    User user=requireUser(req);String action=Json.string(body,"action","");
                    if(!action.isEmpty()){if(!Set.of("WISH","VISITED","REMOVE").contains(action))throw new ApiException(400,"보관함 동작을 확인해 주세요.");saved.update(user.userId(),Json.positiveId(body,"savedId"),action);result=Map.of("ok",true);}
                    else{String token=Json.string(body,"resultToken","");String key=Json.string(body,"saveKey","");if(!key.matches("[a-zA-Z0-9_-]{8,64}"))throw new ApiException(400,"보관 키를 확인해 주세요.");
                        RecommendationService.Result recommendationResult;
                        if(body.has("sourceSavedId")){
                            var sources=saved.list(user.userId(),Json.positiveId(body,"sourceSavedId"));
                            if(sources.isEmpty())throw new ApiException(404,"보관한 추천 결과를 찾을 수 없어요.");
                            recommendationResult=Json.GSON.fromJson((com.google.gson.JsonElement)sources.get(0).get("snapshot"),RecommendationService.Result.class);
                            if(!recommendationResult.resultToken().equals(token))throw new ApiException(409,"보관한 추천 결과를 확인해주세요.");
                        }else{
                            Object last=session.getAttribute("lastRecommendation");
                            if(!(last instanceof RecommendationService.Result currentResult)||!currentResult.resultToken().equals(token)||System.currentTimeMillis()-currentResult.createdAt()>1_800_000)throw new ApiException(409,"추천 결과가 만료됐어요. 게임을 다시 진행해 주세요.");
                            recommendationResult=currentResult;
                        }
                        if(recommendationResult.candidates().isEmpty())throw new ApiException(400,"보관할 추천 결과가 없습니다.");
                        if(body.has("placeId")){
                            if(body.has("worldcupWinnerId"))throw new ApiException(400,"보관할 장소를 하나만 지정해주세요.");
                            long placeId=Json.positiveId(body,"placeId");recommendationResult=RecommendationService.savedPlace(recommendationResult,placeId);key=token+"_pl_"+placeId;
                        }
                        if(body.has("worldcupWinnerId")){
                            long winnerId=Json.positiveId(body,"worldcupWinnerId");
                            recommendationResult=RecommendationService.worldcupWinner(recommendationResult,winnerId);
                            key=token+"_wc_"+winnerId;
                        }
                        result=saved.save(user.userId(),key,recommendationResult);}
                }
                default -> throw new ApiException(404,"요청한 기능을 찾을 수 없습니다.");
            }
            resp.getWriter().write(Json.GSON.toJson(result));
        }catch(SQLException e){ApiFilter.databaseError(resp,e);}
    }
    private User requireUser(HttpServletRequest req){User user=(User)req.getSession().getAttribute("user");if(user==null)throw new ApiException(401,"로그인 후 보관함을 이용해 주세요.");return user;}
}
