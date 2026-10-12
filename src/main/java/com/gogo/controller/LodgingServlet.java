package com.gogo.controller;

import com.gogo.config.ApiException;
import com.gogo.config.Json;
import com.gogo.service.LodgingService;
import com.gogo.service.NationalAreas;
import com.gogo.service.RouteLodgings;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * 여행 루트의 숙소 찾기 (JSON).
 * GET /api/lodgings?lat=&lng=   그 근처 숙소 (가까운 순)
 * GET /api/lodgings?q=이름      이름으로 찾기 (이미 예약한 숙소)
 * 보여준 숙소는 세션에 기억해 두고, 고르기(POST /route action=lodging)는 그 목록에서만 받는다.
 */
@WebServlet("/api/lodgings")
public class LodgingServlet extends HttpServlet {
    private final LodgingService lodgings = new LodgingService();

    @Override protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        List<LodgingService.Lodging> found;
        try {
            String q = req.getParameter("q");
            if (q != null) {
                q = q.strip();
                if (q.length() < 2 || q.length() > 40) throw new ApiException(400, "숙소 이름을 2~40자로 입력해주세요.");
                found = lodgings.search(q);
            } else {
                double lat, lng;
                try { lat = Double.parseDouble(req.getParameter("lat")); lng = Double.parseDouble(req.getParameter("lng")); }
                catch (RuntimeException e) { throw new ApiException(400, "숙소를 찾을 위치를 확인해주세요."); }
                if (!NationalAreas.validCoordinates(lat, lng)) throw new ApiException(400, "숙소를 찾을 위치를 확인해주세요.");
                found = lodgings.nearby(lat, lng);
            }
        } catch (LodgingService.Unavailable e) { throw new ApiException(503, e.getMessage()); }
        RouteLodgings.remember(req.getSession(), found);
        resp.getWriter().write(Json.GSON.toJson(Map.of("items", found)));
    }
}