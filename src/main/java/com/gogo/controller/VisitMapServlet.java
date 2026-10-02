package com.gogo.controller;

import com.gogo.config.*;
import com.gogo.model.User;
import com.gogo.repository.SavedRepository;
import com.gogo.repository.VisitRepository;
import com.gogo.service.DartBoard;
import com.gogo.service.NationalAreas;
import com.google.gson.JsonObject;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.sql.SQLException;
import java.util.*;

/**
 * 보관함의 '나의 여행 지도'.
 * GET  /visit-map      전국 시·군·구 지도 SVG 조각 (누구에게나 같아서 브라우저가 캐시한다)
 * GET  /api/visit-map  로그인한 사람이 다녀온 시·군·구: 보관함에서 '다녀왔어요'로 바꾼 여행 + 직접 찍은 곳
 * POST /api/visit-map  {districtCode, action: ADD | REMOVE} 직접 찍은 도장을 찍거나 지우고, 바뀐 결과를 돌려준다
 */
@WebServlet(urlPatterns = {"/visit-map", "/api/visit-map"})
public class VisitMapServlet extends HttpServlet {
    /** 다녀온 여행 한 곳. x, y는 지도 좌표라 도장을 그 자리에 찍는다. */
    public record Trip(long savedId, String name, double x, double y) {}
    /** 도장이 찍힌 시·군·구 하나. manual은 직접 찍었는지, trips는 이곳의 '다녀왔어요' 여행. */
    public record Stamp(String code, String label, String provinceCode, String provinceName, boolean manual, List<Trip> trips) {}

    private final DartBoard board = DartBoard.get();
    private final SavedRepository saved = new SavedRepository();
    private final VisitRepository visits = new VisitRepository();

    @Override protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (req.getServletPath().equals("/visit-map")) {
            req.setAttribute("board", board);
            resp.setHeader("Cache-Control", "private, max-age=3600");
            req.getRequestDispatcher("/WEB-INF/views/visit-map.jsp").forward(req, resp);
            return;
        }
        try {
            Database.initialize();
            resp.getWriter().write(Json.GSON.toJson(payload(requireUser(req).userId())));
        } catch (SQLException e) { ApiFilter.databaseError(resp, e); }
    }

    @Override protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        var body = Json.body(req);
        try {
            Database.initialize();
            User user = requireUser(req);
            String code = Json.string(body, "districtCode", "");
            if (board.district(code).isEmpty()) throw new ApiException(400, "시·군·구를 확인해 주세요.");
            switch (Json.string(body, "action", "")) {
                case "ADD" -> visits.add(user.userId(), code);
                case "REMOVE" -> visits.remove(user.userId(), code);
                default -> throw new ApiException(400, "도장을 찍을지 지울지 확인해 주세요.");
            }
            resp.getWriter().write(Json.GSON.toJson(payload(user.userId())));
        } catch (SQLException e) { ApiFilter.databaseError(resp, e); }
    }

    private Map<String, Object> payload(long userId) throws SQLException {
        Map<String, List<Trip>> trips = new LinkedHashMap<>();
        for (var entry : saved.list(userId, null)) {
            if (!"VISITED".equals(entry.get("visitStatus"))) continue;
            JsonObject place = ((JsonObject) entry.get("snapshot")).getAsJsonArray("candidates").get(0).getAsJsonObject();
            if (!place.has("latitude") || !place.has("longitude")) continue;
            double[] xy = board.project(place.get("latitude").getAsDouble(), place.get("longitude").getAsDouble());
            DartBoard.District district = districtAt(xy[0], xy[1]);
            if (district == null) continue;
            String name = place.has("name") ? place.get("name").getAsString() : "다녀온 여행지";
            trips.computeIfAbsent(district.getCode(), k -> new ArrayList<>())
                 .add(new Trip(((Number) entry.get("savedId")).longValue(), name, Math.round(xy[0] * 10) / 10.0, Math.round(xy[1] * 10) / 10.0));
        }
        Set<String> manual = new HashSet<>(visits.list(userId));
        Set<String> codes = new LinkedHashSet<>(trips.keySet());
        codes.addAll(manual);
        List<Stamp> stamps = new ArrayList<>();
        for (String code : codes) board.district(code).ifPresent(d -> stamps.add(new Stamp(d.getCode(), d.getLabel(), d.getProvinceCode(), d.getProvinceName(),
                manual.contains(code), trips.getOrDefault(code, List.of()))));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("districts", stamps);
        out.put("districtTotal", board.getDistricts().size());
        out.put("provinceTotal", NationalAreas.ALL.size());
        return out;
    }

    /** 지도 좌표가 속한 시·군·구. 해안·섬 장소는 단순화한 경계선 바로 밖(바다)에 찍힐 수 있어 주변을 조금씩 넓혀 찾는다. */
    private DartBoard.District districtAt(double x, double y) {
        for (double r = 0; r <= 12; r += 3) {
            int steps = r == 0 ? 1 : 12;
            for (int i = 0; i < steps; i++) {
                double a = 2 * Math.PI * i / steps;
                var hit = board.locate(x + r * Math.cos(a), y + r * Math.sin(a));
                if (hit.kind() == DartBoard.Kind.LAND) return hit.district();
            }
        }
        return null;
    }

    private User requireUser(HttpServletRequest req) {
        User user = (User) req.getSession().getAttribute("user");
        if (user == null) throw new ApiException(401, "로그인하면 다녀온 곳이 지도에 도장으로 찍혀요.");
        return user;
    }
}