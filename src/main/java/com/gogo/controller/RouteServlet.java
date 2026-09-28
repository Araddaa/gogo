package com.gogo.controller;

import com.gogo.config.*;
import com.gogo.model.User;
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

    @Override protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        resp.setHeader("Cache-Control", "no-store");
        HttpSession session = req.getSession();
        Long savedId = id(req.getParameter("saved")), start = id(req.getParameter("start"));
        JsonObject snapshot = null;
        String problem = null;
        if (savedId != null) {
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
                var route = routes.plan(snapshot, start);
                double[] view = routes.viewBox(route);
                req.setAttribute("route", route);
                req.setAttribute("view", view);
                req.setAttribute("districts", board.districtsIn(new double[]{view[0], view[1], view[0] + view[2], view[1] + view[3]}));
                // 확대 정도와 상관없이 핀·글자 크기가 화면에서 비슷하도록 지도 단위 배율(unit)을 넘긴다.
                // 지도 카드는 화면에서 대략 가로 360~560px로 보인다. 420px 기준으로 맞추면 글자가 10~16px 사이에 든다.
                double unit = Math.round(view[2] / 420 * 1000) / 1000.0;
                req.setAttribute("unit", unit);
                req.setAttribute("labelled", routes.labelled(route, unit));
                req.setAttribute("savedId", savedId);
            } catch (ApiException e) { problem = e.getMessage(); }
        }
        if (problem != null) { resp.setStatus(savedId != null && problem.contains("찾을 수 없") ? 404 : 200); req.setAttribute("problem", problem); }
        req.getRequestDispatcher("/WEB-INF/views/route.jsp").forward(req, resp);
    }

    private static Long id(String value) {
        if (value == null || !value.matches("\\d{1,18}")) return null;
        long id = Long.parseLong(value);
        return id > 0 ? id : null;
    }
}
