package com.gogo.controller;

import com.gogo.config.*;
import com.gogo.model.User;
import com.gogo.repository.SavedRepository;
import com.gogo.repository.VisitRepository;
import com.gogo.service.DartBoard;
import com.gogo.service.EmdBoard;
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
 * GET  /visit-map              전국 시·군·구 지도 SVG 조각 (누구에게나 같아서 브라우저가 캐시한다)
 * GET  /visit-map/emd?sgg=코드  시·군·구 하나를 확대한 읍면동 지도 SVG 조각
 * GET  /api/visit-map          로그인한 사람이 다녀온 곳: 보관함에서 '다녀왔어요'로 바꾼 여행 + 직접 표시한 시·군·구·읍면동
 * POST /api/visit-map          {districtCode | emdCode, action: ADD | REMOVE} 직접 표시를 넣거나 빼고, 바뀐 결과를 돌려준다
 */
@WebServlet(urlPatterns = {"/visit-map", "/visit-map/emd", "/api/visit-map"})
public class VisitMapServlet extends HttpServlet {
    /** 다녀온 여행 한 곳. x, y는 지도 좌표, emdCode는 그 여행지가 있는 읍면동(모르면 null). */
    public record Trip(long savedId, String name, double x, double y, String emdCode) {}
    /** 다녀온 시·군·구 하나. manual은 시·군·구째로 직접 표시했는지, emdVisited/emdTotal은 그 안에서 다녀온 읍면동 수. */
    public record Stamp(String code, String label, String provinceCode, String provinceName, boolean manual, List<Trip> trips, int emdVisited, int emdTotal) {}
    /** 다녀온 읍면동 하나. manual은 직접 표시했는지, trips는 이곳의 '다녀왔어요' 여행 이름. */
    public record EmdStamp(String code, String name, String sggCode, boolean manual, List<String> trips) {}

    private final DartBoard board = DartBoard.get();
    private final SavedRepository saved = new SavedRepository();
    private final VisitRepository visits = new VisitRepository();

    @Override protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        switch (req.getServletPath()) {
            case "/visit-map" -> {
                req.setAttribute("board", board);
                resp.setHeader("Cache-Control", "private, max-age=3600");
                req.getRequestDispatcher("/WEB-INF/views/visit-map.jsp").forward(req, resp);
            }
            case "/visit-map/emd" -> emdMap(req, resp);
            default -> {
                try {
                    Database.initialize();
                    resp.getWriter().write(Json.GSON.toJson(payload(requireUser(req).userId())));
                } catch (SQLException e) { ApiFilter.databaseError(resp, e); }
            }
        }
    }

    /** 시·군·구 하나를 확대한 읍면동 지도. 둘레의 시·군·구도 흐리게 같이 그려 어디쯤인지 알 수 있게 한다. */
    private void emdMap(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        String sgg = Objects.toString(req.getParameter("sgg"), "");
        var district = board.district(sgg);
        double[] box = EmdBoard.get().box(sgg);
        if (district.isEmpty() || box == null) { resp.sendError(404); return; }
        double pad = Math.max(box[2] - box[0], box[3] - box[1]) * .08 + .5;
        double[] view = {box[0] - pad, box[1] - pad, box[2] + pad, box[3] + pad};
        req.setAttribute("district", district.get());
        req.setAttribute("emds", EmdBoard.get().in(sgg));
        req.setAttribute("around", board.districtsIn(view).stream().filter(d -> !d.getCode().equals(sgg)).toList());
        // viewBox는 한 문자열로 넘긴다(JSP에서 EL 두 개 사이 공백이 사라지는 일을 피하려고).
        req.setAttribute("viewBox", String.format(Locale.ROOT, "%.2f %.2f %.2f %.2f", view[0], view[1], view[2] - view[0], view[3] - view[1]));
        resp.setHeader("Cache-Control", "private, max-age=3600");
        req.getRequestDispatcher("/WEB-INF/views/visit-emd.jsp").forward(req, resp);
    }

    @Override protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        var body = Json.body(req);
        try {
            Database.initialize();
            User user = requireUser(req);
            String action = Json.string(body, "action", "");
            if (!action.equals("ADD") && !action.equals("REMOVE")) throw new ApiException(400, "표시할지 지울지 확인해 주세요.");
            String emdCode = Json.string(body, "emdCode", "");
            if (!emdCode.isEmpty()) {
                var emd = EmdBoard.get().emd(emdCode).orElseThrow(() -> new ApiException(400, "읍면동을 확인해 주세요."));
                if (action.equals("ADD")) visits.addEmd(user.userId(), emd.getCode(), emd.getSggCode()); else visits.removeEmd(user.userId(), emd.getCode());
            } else {
                String code = Json.string(body, "districtCode", "");
                if (board.district(code).isEmpty()) throw new ApiException(400, "시·군·구를 확인해 주세요.");
                if (action.equals("ADD")) visits.add(user.userId(), code); else visits.remove(user.userId(), code);
            }
            resp.getWriter().write(Json.GSON.toJson(payload(user.userId())));
        } catch (SQLException e) { ApiFilter.databaseError(resp, e); }
    }

    private Map<String, Object> payload(long userId) throws SQLException {
        EmdBoard emdBoard = EmdBoard.get();
        Map<String, List<Trip>> trips = new LinkedHashMap<>();
        Map<String, List<String>> emdTrips = new LinkedHashMap<>();
        for (var entry : saved.list(userId, null)) {
            if (!"VISITED".equals(entry.get("visitStatus"))) continue;
            JsonObject place = ((JsonObject) entry.get("snapshot")).getAsJsonArray("candidates").get(0).getAsJsonObject();
            if (!place.has("latitude") || !place.has("longitude")) continue;
            double[] xy = board.project(place.get("latitude").getAsDouble(), place.get("longitude").getAsDouble());
            DartBoard.District district = districtAt(xy[0], xy[1]);
            if (district == null) continue;
            String name = place.has("name") ? place.get("name").getAsString() : "다녀온 여행지";
            String emdCode = emdBoard.locate(district.getCode(), xy[0], xy[1]).map(EmdBoard.Emd::getCode).orElse(null);
            trips.computeIfAbsent(district.getCode(), k -> new ArrayList<>())
                 .add(new Trip(((Number) entry.get("savedId")).longValue(), name, Math.round(xy[0] * 10) / 10.0, Math.round(xy[1] * 10) / 10.0, emdCode));
            if (emdCode != null) emdTrips.computeIfAbsent(emdCode, k -> new ArrayList<>()).add(name);
        }
        // 읍면동: 여행으로 다녀온 곳 + 직접 표시한 곳
        Set<String> manualEmd = new HashSet<>(visits.listEmd(userId));
        Set<String> emdCodes = new LinkedHashSet<>(emdTrips.keySet());
        emdCodes.addAll(manualEmd);
        List<EmdStamp> emdStamps = new ArrayList<>();
        Map<String, Integer> emdCount = new HashMap<>();
        for (String code : emdCodes) emdBoard.emd(code).ifPresent(e -> {
            emdStamps.add(new EmdStamp(e.getCode(), e.getName(), e.getSggCode(), manualEmd.contains(code), emdTrips.getOrDefault(code, List.of())));
            emdCount.merge(e.getSggCode(), 1, Integer::sum);
        });
        // 시·군·구: 여행이 있거나, 시·군·구째로 직접 표시했거나, 안의 읍면동을 하나라도 다녀온 곳
        Set<String> manual = new HashSet<>(visits.list(userId));
        Set<String> codes = new LinkedHashSet<>(trips.keySet());
        codes.addAll(manual);
        codes.addAll(emdCount.keySet());
        List<Stamp> stamps = new ArrayList<>();
        for (String code : codes) board.district(code).ifPresent(d -> stamps.add(new Stamp(d.getCode(), d.getLabel(), d.getProvinceCode(), d.getProvinceName(),
                manual.contains(code), trips.getOrDefault(code, List.of()), emdCount.getOrDefault(code, 0), emdBoard.in(code).size())));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("districts", stamps);
        out.put("emds", emdStamps);
        out.put("districtTotal", board.getDistricts().size());
        out.put("provinceTotal", NationalAreas.ALL.size());
        out.put("emdTotal", emdBoard.total());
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
        if (user == null) throw new ApiException(401, "로그인하면 다녀온 곳이 지도에 표시돼요.");
        return user;
    }
}