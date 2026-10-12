package com.gogo.controller;

import com.gogo.config.*;
import com.gogo.model.*;
import com.gogo.repository.SavedRepository;
import com.gogo.service.*;
import com.google.gson.JsonObject;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.sql.SQLException;

/**
 * 여행 루트 (JSP 페이지).
 * GET /route                 방금 받은 추천 결과(세션)로 루트
 * GET /route?saved={id}      로그인 사용자가 보관한 추천 결과로 루트
 * GET /route?start={placeId} 출발지를 바꿔 다시 짜기
 */
@WebServlet("/route")
public class RouteServlet extends HttpServlet {
    @Override protected void doPost(HttpServletRequest req,HttpServletResponse resp)throws IOException{
        req.setCharacterEncoding("UTF-8");var session=req.getSession(false);
        if(session==null||session.getAttribute("csrfToken")==null||!session.getAttribute("csrfToken").equals(req.getParameter("_csrf"))){resp.sendError(403);return;}
        String key=req.getParameter("sourceKey");
        if(key==null||!key.equals(session.getAttribute("routeSourceKey"))){notice(resp,session,409,"동선이 바뀌었어요. 지금 동선에서 다시 시도해주세요.");return;}
        try{
            if("edit".equals(req.getParameter("action"))){
                if(!(session.getAttribute("routeSourceSnapshot") instanceof JsonObject source))throw new ApiException(409,"동선이 만료됐어요. 새로고침한 뒤 다시 시도해주세요.");
                String ids=req.getParameter("placeIds");
                Database.initialize();var expanded=RoutePlaceService.expand(source,ids,new com.gogo.repository.TravelRepository().places());
                var chosen=RouteEditService.apply(expanded,ids);
                var extras=new com.google.gson.JsonArray();var originalIds=new java.util.HashSet<Long>();
                // Keep only newly selected places, sourced from the trusted catalog. Reset restores the original recommendation.
                if(session.getAttribute("routeBasePlaceIds") instanceof java.util.Set<?> base)for(Object id:base)originalIds.add((Long)id);
                for(var candidate:chosen.getAsJsonArray("candidates"))if(!originalIds.contains(candidate.getAsJsonObject().get("placeId").getAsLong()))extras.add(candidate.deepCopy());
                session.setAttribute("routeExtraPlaces",extras);session.setAttribute("routeCustomIds",ids);
                resp.sendRedirect((String)session.getAttribute("routeSourceUrl"));return;
            }
            // 숙소 고르기·빼기: 숙소 번호만 받고, 이름·좌표는 서버가 보여준 목록(RouteLodgings)에서 가져온다.
            if("lodging".equals(req.getParameter("action"))){RouteLodgings.choose(session,req.getParameter("night"),req.getParameter("contentId"));resp.sendRedirect((String)session.getAttribute("routeSourceUrl"));return;}
            if("clearLodging".equals(req.getParameter("action"))){RouteLodgings.clear(session,req.getParameter("night"));resp.sendRedirect((String)session.getAttribute("routeSourceUrl"));return;}
            if("resetEdit".equals(req.getParameter("action"))){session.removeAttribute("routeCustomIds");session.removeAttribute("routeExtraPlaces");resp.sendRedirect((String)session.getAttribute("routeSourceUrl"));return;}
            RouteOrigin origin=null;
            if(!"true".equals(req.getParameter("clearOrigin"))){
                String rawTime=req.getParameter("departureTime");if(rawTime==null||!rawTime.matches("(?:[01][0-9]|2[0-3]):[0-5][0-9]"))throw new ApiException(400,"출발시간을 확인해주세요.");
                String[] time=rawTime.split(":");
                String duration=req.getParameter("intercityMinutes");Integer minutes;try{minutes=duration==null||duration.isBlank()?null:Integer.valueOf(duration);}catch(NumberFormatException e){throw new ApiException(400,"이동시간을 분 단위 숫자로 입력해주세요.");}
                origin=new RouteOrigin(req.getParameter("originName"),number(req.getParameter("originLat"),ORIGIN),number(req.getParameter("originLng"),ORIGIN),Integer.parseInt(time[0])*60+Integer.parseInt(time[1]),"on".equals(req.getParameter("returnHome")),minutes,"on".equals(req.getParameter("arrivalDayOnly")));
                var test=new JsonObject();test.add("routeOrigin",origin.json());RouteOrigin.read(test);
            }
            if(origin==null)session.removeAttribute("routeOrigin");else session.setAttribute("routeOrigin",origin.json());
            resp.sendRedirect((String)session.getAttribute("routeSourceUrl"));
        }catch(SQLException e){notice(resp,session,503,"여행지 정보를 불러오지 못했어요. 잠시 후 다시 시도해주세요.");}
        catch(ApiException e){notice(resp,session,e.status,e.getMessage());}
        // Any other RuntimeException is a bug: it reaches the container (logged, 500 page) instead of posing as bad input.
    }
    static final String NOTICE="routeNotice";
    private static final String ORIGIN="출발지를 지도에서 다시 골라주세요.";
    private static double number(String value,String message){
        if(value==null)throw new ApiException(400,message);
        try{double parsed=Double.parseDouble(value);if(!Double.isFinite(parsed))throw new NumberFormatException();return parsed;}
        catch(NumberFormatException e){throw new ApiException(400,message);}
    }
    /** A form error goes back to the route with its message (a sendError message is never shown by the error page). */
    private static void notice(HttpServletResponse resp,HttpSession session,int status,String message)throws IOException{
        Object back=session.getAttribute("routeSourceUrl");
        if(!(back instanceof String url)){resp.sendError(status);return;}
        session.setAttribute(NOTICE,message);
        resp.sendRedirect(url);
    }
    private final DartBoard board = DartBoard.get();
    private final RouteService routes = new RouteService(board);
    private final SavedRepository saved = new SavedRepository();
    private final RouteGeometryService geometry = new RouteGeometryService();

    @Override protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        resp.setHeader("Cache-Control", "no-store");
        HttpSession session = req.getSession();
        if (session.getAttribute(NOTICE) instanceof String notice) { session.removeAttribute(NOTICE); req.setAttribute(NOTICE, notice); }
        Long savedId = id(req.getParameter("saved")), start = id(req.getParameter("start"));
        JsonObject snapshot = null;
        String problem = null;
        String archiveToken=req.getParameter("archive");
        if(req.getParameter("savedPlaces")!=null){
            if(!(session.getAttribute("user") instanceof User user))problem="보관함 동선은 로그인한 뒤 만들 수 있어요.";
            else try{
                String ids=req.getParameter("savedPlaces");
                if(!ids.matches("[0-9,]{1,240}"))throw new ApiException(400,"동선에 넣을 보관 항목을 확인해주세요.");
                var distinct=new java.util.LinkedHashSet<Long>();for(String value:ids.split(",",-1)){
                    Long selected=id(value);if(selected==null)throw new ApiException(400,"보관 항목을 확인해주세요.");distinct.add(selected);
                }
                if(distinct.size()<2||distinct.size()>12)throw new ApiException(400,"동선은 2~12곳을 선택해주세요.");
                Database.initialize();var candidates=new com.google.gson.JsonArray();var seen=new java.util.HashSet<Long>();
                for(long selected:distinct){
                    var items=saved.list(user.userId(),selected);if(items.isEmpty())throw new ApiException(404,"선택한 보관 항목을 찾을 수 없어요.");
                    var item=((com.google.gson.JsonElement)items.get(0).get("snapshot")).getAsJsonObject();
                    var place=item.getAsJsonArray("candidates").get(0).getAsJsonObject();
                    if(seen.add(place.get("placeId").getAsLong()))candidates.add(place.deepCopy());
                }
                if(candidates.size()<2)throw new ApiException(400,"서로 다른 여행지를 두 곳 이상 선택해주세요.");
                var condition=new JsonObject();condition.addProperty("periodCode",req.getParameter("periodCode")==null?"ONE_NIGHT":req.getParameter("periodCode"));
                condition.addProperty("transportCode",req.getParameter("transportCode")==null?"PUBLIC":req.getParameter("transportCode"));condition.addProperty("travelStyleCode","BALANCED");
                snapshot=new JsonObject();snapshot.add("candidates",candidates);snapshot.add("tripCondition",TravelRules.tripCondition(condition));
                String fillMode=RouteFillService.mode(req.getParameter("fillMode"));
                if(fillMode.equals("AUTO_FILL"))snapshot.add("appliedPreference",Json.GSON.toJsonTree(new com.gogo.repository.UserRepository().preferences(user.userId())));
                snapshot=RouteFillService.prepare(snapshot,fillMode,fillMode.equals("AUTO_FILL")?new com.gogo.repository.TravelRepository().places():java.util.List.of());
                archiveToken=java.util.UUID.randomUUID().toString();
                session.setAttribute("archiveRouteToken",archiveToken);session.setAttribute("archiveRouteSnapshot",snapshot);session.setAttribute("archiveRouteUserId",user.userId());
                resp.sendRedirect(req.getContextPath()+"/route?archive="+archiveToken);return;
            }catch(ApiException e){problem=e.getMessage();}catch(SQLException e){problem="보관함에 연결할 수 없어요. 잠시 후 다시 시도해주세요.";}
        }else if(archiveToken!=null){
            if(session.getAttribute("user") instanceof User user&&archiveToken.equals(session.getAttribute("archiveRouteToken"))&&java.util.Objects.equals(user.userId(),session.getAttribute("archiveRouteUserId"))&&session.getAttribute("archiveRouteSnapshot") instanceof JsonObject archiveSnapshot)snapshot=archiveSnapshot.deepCopy();
            else problem="보관함 동선이 만료됐어요. 보관함에서 다시 선택해주세요.";
        }else if (savedId != null) {
            if (!(session.getAttribute("user") instanceof User user)) problem = "보관한 여행의 루트는 로그인한 뒤 볼 수 있어요.";
            else {
                try {
                    Database.initialize();
                    var items = saved.list(user.userId(), savedId);
                    if (items.isEmpty()) problem = "보관한 여행을 찾을 수 없어요.";
                    else snapshot = ((com.google.gson.JsonElement) items.get(0).get("snapshot")).getAsJsonObject();
                } catch (SQLException e) { problem = "데이터베이스에 연결할 수 없어요. 잠시 후 다시 시도해 주세요."; }
            }
        } else if (session.getAttribute("lastRecommendation") instanceof RecommendationService.Result result) {
            snapshot = Json.GSON.toJsonTree(result).getAsJsonObject();
        } else problem = "아직 추천 결과가 없어요. 게임으로 여행지를 먼저 찾아주세요.";

        if (snapshot != null) {
            try {
                String sourceKey=archiveToken!=null?"archive:"+archiveToken:savedId!=null?"saved:"+savedId:"result:"+snapshot.get("resultToken").getAsString();
                if(!sourceKey.equals(session.getAttribute("routeSourceKey"))){session.removeAttribute("routeOrigin");session.removeAttribute("routeCustomIds");session.removeAttribute("routeExtraPlaces");session.removeAttribute(RouteLodgings.CHOSEN);}
                session.setAttribute("routeSourceKey",sourceKey);
                String sourceUrl=req.getContextPath()+"/route"+(archiveToken!=null?"?archive="+archiveToken:savedId!=null?"?saved="+savedId:"");
                session.setAttribute("routeSourceUrl",sourceUrl);
                if(session.getAttribute("csrfToken")==null)session.setAttribute("csrfToken",java.util.UUID.randomUUID().toString());
                snapshot=snapshot.deepCopy();if(session.getAttribute("routeOrigin") instanceof JsonObject origin)snapshot.add("routeOrigin",origin.deepCopy());
                JsonObject lodgings=RouteLodgings.chosen(session);if(lodgings!=null)snapshot.add("routeLodgings",lodgings.deepCopy());
                var baseIds=new java.util.HashSet<Long>();for(var candidate:snapshot.getAsJsonArray("candidates"))baseIds.add(candidate.getAsJsonObject().get("placeId").getAsLong());session.setAttribute("routeBasePlaceIds",baseIds);
                if(session.getAttribute("routeExtraPlaces") instanceof com.google.gson.JsonArray extras)RoutePlaceService.merge(snapshot,extras);
                session.setAttribute("routeSourceSnapshot",snapshot.deepCopy());
                req.setAttribute("routePlacesJson",Json.GSON.toJson(snapshot.getAsJsonArray("candidates")));
                if(session.getAttribute("routeCustomIds") instanceof String ids)snapshot=RouteEditService.apply(snapshot,ids);
                req.setAttribute("origin",RouteOrigin.read(snapshot));req.setAttribute("sourceKey",sourceKey);req.setAttribute("csrf",session.getAttribute("csrfToken"));
                // 1) 직선 추정으로 순서를 정하고 2) 그 구간들의 실제 도로·보행 경로를 한꺼번에 받아 3) 실측 시간으로 다시 짠다.
                var estimate = routes.planForRouting(snapshot, start);
                var paths = fetchPaths(estimate);
                var route = routes.plan(snapshot, start, timer(paths));
                // Actual travel times can move a day boundary. That creates different
                // last-stop → hotel / hotel → first-stop legs than the preview queried.
                for(int pass=0;pass<2&&!paths.keySet().containsAll(routeLegKeys(route));pass++){
                    paths.putAll(fetchPaths(route));
                    route=routes.plan(snapshot,start,timer(paths));
                }
                if(!paths.keySet().containsAll(routeLegKeys(route)))paths.putAll(fetchPaths(route));
                var mapData=new java.util.LinkedHashMap<String,Object>(mapData(route,paths));
                RouteOrigin origin=RouteOrigin.read(snapshot);
                if(origin!=null)mapData.put("origin",java.util.Map.of("name",origin.name(),"lat",origin.lat(),"lng",origin.lng(),"returnHome",origin.returnHome()));
                var visited=new java.util.HashSet<Long>();for(var day:route.getDays())for(var stop:day.getStops())visited.add(stop.getPlaceId());
                var pending=new com.google.gson.JsonArray();for(var candidate:snapshot.getAsJsonArray("candidates"))if(!visited.contains(candidate.getAsJsonObject().get("placeId").getAsLong()))pending.add(candidate);
                mapData.put("pendingPlaces",pending);
                req.setAttribute("mapJson", Json.GSON.toJson(mapData));
                // 시간 제한으로 빠진 후보의 경로는 화면 집계에서도 제외한다.
                paths.keySet().retainAll(routeLegKeys(route));
                req.setAttribute("roadCount", paths.values().stream().filter(p -> p.road != null).count());
                req.setAttribute("footCount", paths.values().stream().filter(p -> p.foot != null).count());
                req.setAttribute("routingPaused", RouteGeometryService.paused());
                double[] view = route.getStopCount()==0&&origin!=null?new double[]{board.project(origin.lat(),origin.lng())[0]-60,board.project(origin.lat(),origin.lng())[1]-60,120,120}:routes.viewBox(route);
                req.setAttribute("route", route);
                var sharedSeed=SharedTripService.initial();sharedSeed.addProperty("title",route.getTitle());sharedSeed.addProperty("dayCount",Math.max(1,route.getDays().size()));var sharedStops=new com.google.gson.JsonArray();
                for(var day:route.getDays())for(var stop:day.getStops())for(var candidate:snapshot.getAsJsonArray("candidates"))if(candidate.getAsJsonObject().get("placeId").getAsLong()==stop.getPlaceId()){var sharedPlace=candidate.getAsJsonObject().deepCopy();sharedPlace.addProperty("day",day.getNumber());sharedStops.add(sharedPlace);break;}
                sharedSeed.add("stops",sharedStops);
                var sharedLodgings=new com.google.gson.JsonObject();
                for(var day:route.getDays())if(day.getLodging()!=null&&day.getNumber()<sharedSeed.get("dayCount").getAsInt()) {
                    var l=day.getLodging();var o=new com.google.gson.JsonObject();
                    o.addProperty("contentId",l.getContentId());o.addProperty("name",l.getName());o.addProperty("address",l.getAddress());
                    o.addProperty("latitude",l.getLatitude());o.addProperty("longitude",l.getLongitude());
                    sharedLodgings.add(String.valueOf(day.getNumber()),o);
                }
                sharedSeed.add("lodgings",sharedLodgings);session.setAttribute("sharedTripSeed",sharedSeed);
                req.setAttribute("customIds",session.getAttribute("routeCustomIds"));
                req.setAttribute("view", view);
                req.setAttribute("districts", board.districtsIn(new double[]{view[0], view[1], view[0] + view[2], view[1] + view[3]}));
                // 확대 정도와 상관없이 핀·글자 크기가 화면에서 비슷하도록 지도 단위 배율(unit)을 넘긴다.
                // 지도 카드는 화면에서 대략 가로 360~560px로 보인다. 420px 기준으로 맞추면 글자가 10~16px 사이에 든다.
                double unit = Math.round(view[2] / 420 * 1000) / 1000.0;
                req.setAttribute("unit", unit);
                req.setAttribute("labelled", routes.labelled(route, unit));
                req.setAttribute("savedId", savedId);
                req.setAttribute("archiveToken",archiveToken);
            } catch (ApiException e) { problem = e.getMessage(); }
        }
        if (problem != null) { resp.setStatus(savedId != null && problem.contains("찾을 수 없") ? 404 : 200); req.setAttribute("problem", problem); }
        req.getRequestDispatcher("/WEB-INF/views/route.jsp").forward(req, resp);
    }

    /** 한 구간의 실제 경로. 받지 못했으면 null. */
    record LegPaths(RouteGeometryService.Path road, RouteGeometryService.Path foot) {}
    /** 대중교통 여행에서 이 거리(직선 km) 이하 구간은 걸어서 가는 것으로 본다. */
    private static final double WALK_INSTEAD_KM = 1.5;

    private static String legKey(double aLat, double aLng, double bLat, double bLng) {
        return String.format(java.util.Locale.ROOT, "%.5f,%.5f;%.5f,%.5f", aLat, aLng, bLat, bLng);
    }

    private static java.util.Set<String> routeLegKeys(TripRoute route) {
        java.util.Set<String> keys = new java.util.HashSet<>();
        for (double[] leg : chain(route)) keys.add(legKey(leg[0], leg[1], leg[2], leg[3]));
        return keys;
    }

    /** 루트의 모든 이동 구간 [출발 위도, 경도, 도착 위도, 경도]. 방문지 사이에 그날 밤 숙소가 끼면 숙소를 거쳐 간다. */
    private static java.util.List<double[]> chain(TripRoute route) {
        java.util.List<double[]> legs = new java.util.ArrayList<>();
        double[] previous = null;
        for (RouteDay day : route.getDays()) {
            java.util.List<double[]> points = new java.util.ArrayList<>();
            for (RouteStop s : day.getStops()) points.add(new double[]{s.getLatitude(), s.getLongitude()});
            if (day.getLodging() != null) points.add(new double[]{day.getLodging().getLatitude(), day.getLodging().getLongitude()});
            for (double[] p : points) {
                if (previous != null) legs.add(new double[]{previous[0], previous[1], p[0], p[1]});
                previous = p;
            }
        }
        return legs;
    }
    /** 루트의 모든 구간(다음 날 아침 이동 포함)의 도로 경로와, 걸을 만한 구간의 보행 경로를 병렬로 받는다. */
    private java.util.Map<String, LegPaths> fetchPaths(TripRoute route) {
        java.util.List<RouteGeometryService.Point[]> all = new java.util.ArrayList<>(), walkable = new java.util.ArrayList<>();
        for (double[] l : chain(route)) {   // 숙소를 거쳐 가는 구간도 실제 경로를 받는다
            var leg = new RouteGeometryService.Point[]{new RouteGeometryService.Point(l[0], l[1]), new RouteGeometryService.Point(l[2], l[3])};
            all.add(leg);
            if (TravelRules.distanceKm(l[0], l[1], l[2], l[3]) <= RouteGeometryService.WALKABLE_KM) walkable.add(leg);
        }
        // 도로·도보를 한꺼번에 보내 같은 대기 시간 안에 받는다.
        var fetched = geometry.fetch(java.util.Map.of(RouteGeometryService.Profile.ROAD, all, RouteGeometryService.Profile.FOOT, walkable));
        var roads = fetched; var feet = fetched;
        java.util.Map<String, LegPaths> out = new java.util.HashMap<>();
        for (var leg : all) {
            out.put(legKey(leg[0].lat(), leg[0].lng(), leg[1].lat(), leg[1].lng()), new LegPaths(
                roads.get(RouteGeometryService.key(RouteGeometryService.Profile.ROAD, leg[0], leg[1])),
                feet.get(RouteGeometryService.key(RouteGeometryService.Profile.FOOT, leg[0], leg[1]))));
        }
        return out;
    }

    /** 자동차: 도로 시간 + 주차 5분. 가까운 대중교통 구간은 보행 경로가 확인된 때만 도보로 표시한다. */
    private static RouteService.LegTimer timer(java.util.Map<String, LegPaths> paths) {
        return (aLat, aLng, bLat, bLng, transit) -> {
            LegPaths p = paths.get(legKey(aLat, aLng, bLat, bLng));
            double straight = TravelRules.distanceKm(aLat, aLng, bLat, bLng);
            if (transit && straight <= WALK_INSTEAD_KM) {
                if (p != null && p.foot() != null)
                    return new RouteService.Timing(p.foot().km(), Math.max(5, (int) Math.ceil(p.foot().minutes() / 5.0) * 5), "도보 실측");
                // A nearby coordinate alone does not prove a walkable connection.
                return RouteService.ESTIMATE.time(aLat,aLng,bLat,bLng,true);
            }
            if (p != null && !transit && p.road() != null)
                return new RouteService.Timing(p.road().km(), (int) Math.ceil((p.road().minutes() + 5) / 5.0) * 5, "도로 실측");
            return RouteService.ESTIMATE.time(aLat, aLng, bLat, bLng, transit);
        };
    }

    /** 상세 지도(route-map.js)가 그릴 자료: 날짜별 방문지와 구간별 도로·도보 경로. */
    private static java.util.Map<String, Object> mapData(TripRoute route, java.util.Map<String, LegPaths> paths) {
        java.util.List<Object> days = new java.util.ArrayList<>();
        double[] previous = null;
        for (RouteDay day : route.getDays()) {
            java.util.List<Object> stops = new java.util.ArrayList<>(), legs = new java.util.ArrayList<>();
            for (RouteStop s : day.getStops()) {
                stops.add(java.util.Map.of("order", s.getOrder(), "placeId",s.getPlaceId(), "name", s.getName(), "lat", s.getLatitude(), "lng", s.getLongitude(), "arrive", s.getArrive(), "leave", s.getLeave()));
                double[] here = {s.getLatitude(), s.getLongitude()};
                if (previous != null) legs.add(leg(paths, previous, here, s.isOvernightLeg()));
                previous = here;
            }
            java.util.Map<String, Object> entry = new java.util.LinkedHashMap<>();
            entry.put("number", day.getNumber()); entry.put("color", day.getColor()); entry.put("stops", stops); entry.put("legs", legs);
            RouteLodging lodging = day.getLodging();
            if (lodging != null) {   // 마지막 방문지 → 숙소. 다음 날 아침은 숙소에서 출발한다.
                double[] here = {lodging.getLatitude(), lodging.getLongitude()};
                if (previous != null) legs.add(leg(paths, previous, here, false));
                previous = here;
                entry.put("lodging", java.util.Map.of("name", lodging.getName(), "lat", here[0], "lng", here[1], "arrive", lodging.getArrive()));
            }
            days.add(entry);
        }
        return java.util.Map.of("travelMode", route.getTravelMode(), "days", days);
    }

    private static java.util.Map<String, Object> leg(java.util.Map<String, LegPaths> paths, double[] from, double[] to, boolean overnight) {
        LegPaths p = paths.get(legKey(from[0], from[1], to[0], to[1]));
        java.util.Map<String, Object> leg = new java.util.LinkedHashMap<>();
        leg.put("from", from);
        leg.put("to", to);
        leg.put("overnight", overnight);
        if (p != null && p.road() != null) leg.put("road", java.util.Map.of("km", p.road().km(), "min", p.road().minutes(), "coords", p.road().coords()));
        if (p != null && p.foot() != null) leg.put("foot", java.util.Map.of("km", p.foot().km(), "min", p.foot().minutes(), "coords", p.foot().coords()));
        return leg;
    }

    private static Long id(String value) {
        if (value == null || !value.matches("\\d{1,18}")) return null;
        long id = Long.parseLong(value);
        return id > 0 ? id : null;
    }
}
