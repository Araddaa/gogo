package com.gogo.controller;

import com.gogo.config.*;
import com.gogo.model.*;
import com.gogo.service.*;
import com.google.gson.JsonObject;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.security.SecureRandom;
import java.sql.SQLException;
import java.util.*;

/**
 * 다트 여행 지도 (JSP 페이지).
 * GET  /dart            지도·티켓·여권을 JSP로 렌더링
 * POST /dart/throw      한 발 던지기 (당겨서 조준한 x, y 또는 lucky=1). fetch 요청이면 갱신할 JSP 조각을, 폼 제출이면 /dart로 되돌린다.
 * POST /dart/choose     고른 티켓(ticket)으로 추천을 만들고 추천 결과 화면으로 이동.
 *                       반경은 이동 수단으로 정한다(대중교통 10km, 그 밖 20km). 0건이면 그 티켓에 "20km로 넓혀 찾기"를 띄우고,
 *                       radius=20을 함께 보내면 넓힌 반경으로 다시 찾는다.
 * POST /dart/new        새 판
 * 모든 POST는 세션 CSRF 토큰(_csrf)을 확인한다.
 */
@WebServlet(urlPatterns = {"/dart", "/dart/*"})
public class DartServlet extends HttpServlet {
    private static final String ROUND = "dartRound", PASSPORT = "dartPassport", FLASH = "dartFlash", WIDEN = "dartWiden";
    private final DartBoard board = DartBoard.get();
    private final DartGame game = new DartGame(board);
    private final RecommendationService recommendation = new RecommendationService();
    private final SecureRandom random = new SecureRandom();

    @Override protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (req.getPathInfo() != null && !"/".equals(req.getPathInfo())) { resp.sendError(404); return; }
        HttpSession session = req.getSession();
        if (session.getAttribute("csrfToken") == null) session.setAttribute("csrfToken", UUID.randomUUID().toString());
        Object flash = session.getAttribute(FLASH);
        session.removeAttribute(FLASH);
        prepare(req, session);
        req.setAttribute("flash", flash);
        resp.setHeader("Cache-Control", "no-store");
        req.getRequestDispatcher("/WEB-INF/views/dart.jsp").forward(req, resp);
    }

    @Override protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        req.setCharacterEncoding("UTF-8");
        HttpSession session = req.getSession(false);
        boolean fetch = "fetch".equals(req.getHeader("X-Requested-With"));
        String token = session == null ? null : (String) session.getAttribute("csrfToken");
        if (token == null || !token.equals(req.getParameter("_csrf"))) { fail(req, resp, fetch, 403, "세션이 만료됐어요. 새로고침 후 다시 던져주세요."); return; }
        DartRound round = round(session);
        switch (Objects.toString(req.getPathInfo(), "")) {
            case "/throw" -> {
                if (round.isFinished()) { fail(req, resp, fetch, 409, "다트 세 발을 모두 던졌어요. 티켓을 고르거나 새 판을 시작하세요."); return; }
                DartTicket ticket;
                try {
                    boolean lucky = "1".equals(req.getParameter("lucky"));
                    double x = lucky ? 0 : number(req.getParameter("x")), y = lucky ? 0 : number(req.getParameter("y"));
                    var focus = board.focus(provinceCode(condition(session)));
                    synchronized (session) { ticket = game.throwDart(round, passport(session), x, y, lucky, DartGame.allowedProvinces(condition(session)), random, focus == null ? 1 : focus.scale()); }
                } catch (IllegalArgumentException | IllegalStateException e) { fail(req, resp, fetch, 400, e.getMessage()); return; }
                if (!fetch) { session.setAttribute(FLASH, ticket.getMessage()); resp.sendRedirect(req.getContextPath() + "/dart"); return; }
                prepare(req, session);
                req.setAttribute("ticket", ticket);
                resp.setHeader("Cache-Control", "no-store");
                req.getRequestDispatcher("/WEB-INF/views/dart-throw.jsp").forward(req, resp);
            }
            case "/choose" -> {
                Optional<DartTicket> ticket;
                try { ticket = round.hitTicket(Integer.parseInt(Objects.toString(req.getParameter("ticket"), ""))); }
                catch (NumberFormatException e) { ticket = Optional.empty(); }
                if (ticket.isEmpty()) { fail(req, resp, false, 400, "고를 수 있는 여행 티켓이 아니에요."); return; }
                int radius = DartGame.startRadiusKm(condition(session));
                if (req.getParameter("radius") != null) {
                    // 넓히기는 20km 한 가지만 받는다. 이미 20km에서 시작한 경우에도 같은 값이라 문제없다.
                    if (!String.valueOf(DartGame.MAX_RADIUS_KM).equals(req.getParameter("radius"))) { fail(req, resp, false, 400, "넓혀 찾을 수 있는 반경은 20km예요."); return; }
                    radius = DartGame.MAX_RADIUS_KM;
                }
                try {
                    Database.initialize();
                    var result = recommendation.recommend(DartGame.recommendationBody(ticket.get(), condition(session), radius), session);
                    if (result.candidates().isEmpty()) {
                        String label = ticket.get().getLabel();
                        if (DartGame.canWiden(radius)) {
                            session.setAttribute(WIDEN, ticket.get().getNumber());
                            fail(req, resp, false, 422, label + " 반경 " + radius + "km 안에는 추천할 곳이 없어요. 20km로 넓혀 찾아볼까요?");
                        } else {
                            session.removeAttribute(WIDEN);
                            fail(req, resp, false, 422, label + " 반경 " + radius + "km 안에도 조건에 맞는 여행지가 없어요. 다른 티켓을 고르거나 여행 조건을 바꿔보세요.");
                        }
                        return;
                    }
                } catch (ApiException e) { fail(req, resp, false, e.status, e.getMessage()); return; }
                catch (SQLException e) { fail(req, resp, false, 503, "데이터베이스에 연결할 수 없어요. 잠시 후 다시 골라주세요."); return; }
                session.removeAttribute(WIDEN);
                session.setAttribute(ROUND, new DartRound());
                resp.setStatus(303);
                resp.setHeader("Location", req.getContextPath() + "/#result");
            }
            case "/new" -> { session.removeAttribute(WIDEN); session.setAttribute(ROUND, new DartRound()); resp.sendRedirect(req.getContextPath() + "/dart"); }
            default -> resp.sendError(404);
        }
    }

    /** JSP가 쓰는 공통 모델. */
    private void prepare(HttpServletRequest req, HttpSession session) {
        Set<String> allowed = DartGame.allowedProvinces(condition(session));
        Map<String, Boolean> allowedMap = new HashMap<>();
        for (var area : NationalAreas.ALL) allowedMap.put(area.code(), allowed.contains(area.code()));
        DartRound round = round(session);
        Set<String> picked = new HashSet<>();
        for (DartTicket t : round.getTickets()) if (t.isHit()) picked.add(t.getCode());
        req.setAttribute("board", board);
        req.setAttribute("focus", board.focus(provinceCode(condition(session))));
        req.setAttribute("allowed", allowedMap);
        req.setAttribute("allowedCount", allowed.size());
        req.setAttribute("picked", picked);
        req.setAttribute("round", round);
        req.setAttribute("passport", passport(session));
        req.setAttribute("csrf", session.getAttribute("csrfToken"));
        req.setAttribute("provinceTotal", NationalAreas.ALL.size());
        req.setAttribute("startRadius", DartGame.startRadiusKm(condition(session)));
        req.setAttribute("maxRadius", DartGame.MAX_RADIUS_KM);
        req.setAttribute("widen", session.getAttribute(WIDEN));   // 넓혀 찾기 버튼을 띄울 티켓 번호 (없으면 null)
    }

    private void fail(HttpServletRequest req, HttpServletResponse resp, boolean fetch, int status, String message) throws IOException {
        if (fetch) {
            resp.setStatus(status);
            resp.setContentType("text/plain;charset=UTF-8");
            resp.getWriter().write(message);
            return;
        }
        req.getSession().setAttribute(FLASH, message);
        resp.sendRedirect(req.getContextPath() + "/dart");
    }

    private static DartRound round(HttpSession session) {
        if (session.getAttribute(ROUND) instanceof DartRound round) return round;
        DartRound round = new DartRound();
        session.setAttribute(ROUND, round);
        return round;
    }
    private static DartPassport passport(HttpSession session) {
        if (session.getAttribute(PASSPORT) instanceof DartPassport passport) return passport;
        DartPassport passport = new DartPassport();
        session.setAttribute(PASSPORT, passport);
        return passport;
    }
    private static JsonObject condition(HttpSession session) {
        return session.getAttribute("tripCondition") instanceof JsonObject condition ? condition : new JsonObject();
    }
    /** 여행 조건에서 하나만 고른 시·도. 전국이면 빈 문자열. */
    private static String provinceCode(JsonObject condition) {
        if (condition == null || !condition.has("provinceCode") || condition.get("provinceCode").isJsonNull()) return "";
        return condition.get("provinceCode").getAsString();
    }
    private static double number(String value) {
        try { return Double.parseDouble(Objects.toString(value, "")); }
        catch (NumberFormatException e) { throw new IllegalArgumentException("조준 좌표를 확인해 주세요."); }
    }
}