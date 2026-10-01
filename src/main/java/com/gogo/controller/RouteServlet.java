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
    private final DartBoard board = DartBoard.get();
    private final RouteService routes = new RouteService(board);
    private final SavedRepository saved = new SavedRepository();
    private final RouteGeometryService geometry = new RouteGeometryService();

    @Override protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        resp.setHeader("Cache-Control", "no-store");
        HttpSession session = req.getSession();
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
                // 1) 직선 추정으로 순서를 정하고 2) 그 구간들의 실제 도로·보행 경로를 한꺼번에 받아 3) 실측 시간으로 다시 짠다.
                var estimate = routes.planForRouting(snapshot, start);
                var paths = fetchPaths(estimate);
                var route = routes.plan(snapshot, start, timer(paths));
                req.setAttribute("mapJson", Json.GSON.toJson(mapData(route, paths)));
                // 시간 제한으로 빠진 후보의 경로는 화면 집계에서도 제외한다.
                paths.keySet().retainAll(routeLegKeys(route));
                req.setAttribute("roadCount", paths.values().stream().filter(p -> p.road != null).count());
                req.setAttribute("footCount", paths.values().stream().filter(p -> p.foot != null).count());
                req.setAttribute("routingPaused", RouteGeometryService.paused());
                double[] view = routes.viewBox(route);
                req.setAttribute("route", route);
                req.setAttribute("routePlacesJson",Json.GSON.toJson(snapshot.getAsJsonArray("candidates")));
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
        RouteStop previous = null;
        for (RouteDay day : route.getDays()) for (RouteStop s : day.getStops()) {
            if (previous != null) keys.add(legKey(previous.getLatitude(), previous.getLongitude(), s.getLatitude(), s.getLongitude()));
            previous = s;
        }
        return keys;
    }

    /** 루트의 모든 구간(다음 날 아침 이동 포함)의 도로 경로와, 걸을 만한 구간의 보행 경로를 병렬로 받는다. */
    private java.util.Map<String, LegPaths> fetchPaths(TripRoute route) {
        java.util.List<RouteGeometryService.Point[]> all = new java.util.ArrayList<>(), walkable = new java.util.ArrayList<>();
        RouteStop previous = null;
        for (RouteDay day : route.getDays()) for (RouteStop s : day.getStops()) {
            if (previous != null) {
                var leg = new RouteGeometryService.Point[]{new RouteGeometryService.Point(previous.getLatitude(), previous.getLongitude()), new RouteGeometryService.Point(s.getLatitude(), s.getLongitude())};
                all.add(leg);
                if (TravelRules.distanceKm(previous.getLatitude(), previous.getLongitude(), s.getLatitude(), s.getLongitude()) <= RouteGeometryService.WALKABLE_KM) walkable.add(leg);
            }
            previous = s;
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

    /** 자동차: 실제 도로 시간 + 주차 5분. 대중교통: 1.5km 이하는 실제 걷는 시간, 나머지는 평균 속도 추정. 경로가 없으면 추정. */
    private static RouteService.LegTimer timer(java.util.Map<String, LegPaths> paths) {
        return (aLat, aLng, bLat, bLng, transit) -> {
            LegPaths p = paths.get(legKey(aLat, aLng, bLat, bLng));
            double straight = TravelRules.distanceKm(aLat, aLng, bLat, bLng);
            if (transit && straight <= WALK_INSTEAD_KM) {
                if (p != null && p.foot() != null)
                    return new RouteService.Timing(p.foot().km(), Math.max(5, (int) Math.ceil(p.foot().minutes() / 5.0) * 5), "도보 실측");
                double km = straight * RouteService.ROAD_FACTOR; // 보행 경로를 못 받았으면 시속 4.5km로 어림한다
                return new RouteService.Timing(km, Math.max(5, (int) Math.ceil(km / 4.5 * 60 / 5) * 5), "도보 추정");
            }
            if (p != null && !transit && p.road() != null)
                return new RouteService.Timing(p.road().km(), (int) Math.ceil((p.road().minutes() + 5) / 5.0) * 5, "도로 실측");
            return RouteService.ESTIMATE.time(aLat, aLng, bLat, bLng, transit);
        };
    }

    /** 상세 지도(route-map.js)가 그릴 자료: 날짜별 방문지와 구간별 도로·도보 경로. */
    private static java.util.Map<String, Object> mapData(TripRoute route, java.util.Map<String, LegPaths> paths) {
        java.util.List<Object> days = new java.util.ArrayList<>();
        RouteStop previous = null;
        for (RouteDay day : route.getDays()) {
            java.util.List<Object> stops = new java.util.ArrayList<>(), legs = new java.util.ArrayList<>();
            for (RouteStop s : day.getStops()) {
                stops.add(java.util.Map.of("order", s.getOrder(), "name", s.getName(), "lat", s.getLatitude(), "lng", s.getLongitude(), "arrive", s.getArrive(), "leave", s.getLeave()));
                if (previous != null) {
                    LegPaths p = paths.get(legKey(previous.getLatitude(), previous.getLongitude(), s.getLatitude(), s.getLongitude()));
                    java.util.Map<String, Object> leg = new java.util.LinkedHashMap<>();
                    leg.put("from", new double[]{previous.getLatitude(), previous.getLongitude()});
                    leg.put("to", new double[]{s.getLatitude(), s.getLongitude()});
                    leg.put("overnight", s.isOvernightLeg());
                    if (p != null && p.road() != null) leg.put("road", java.util.Map.of("km", p.road().km(), "min", p.road().minutes(), "coords", p.road().coords()));
                    if (p != null && p.foot() != null) leg.put("foot", java.util.Map.of("km", p.foot().km(), "min", p.foot().minutes(), "coords", p.foot().coords()));
                    legs.add(leg);
                }
                previous = s;
            }
            days.add(java.util.Map.of("number", day.getNumber(), "color", day.getColor(), "stops", stops, "legs", legs));
        }
        return java.util.Map.of("travelMode", route.getTravelMode(), "days", days);
    }

    private static Long id(String value) {
        if (value == null || !value.matches("\\d{1,18}")) return null;
        long id = Long.parseLong(value);
        return id > 0 ? id : null;
    }
}
