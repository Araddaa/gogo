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
 * POST /dart/throw      한 발 던지기 (x, y 또는 lucky=1). fetch 요청이면 갱신할 JSP 조각을, 폼 제출이면 /dart로 되돌린다.
 * POST /dart/choose     고른 티켓(ticket)으로 추천을 만들고 추천 결과 화면으로 이동
 * POST /dart/new        새 판
 * POST /dart/speed      조준선 속도(slow·normal·fast)
 * 모든 POST는 세션 CSRF 토큰(_csrf)을 확인한다.
 */
@WebServlet(urlPatterns = {"/dart", "/dart/*"})
public class DartServlet extends HttpServlet {
    private static final String ROUND = "dartRound", PASSPORT = "dartPassport", FLASH = "dartFlash";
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
                    synchronized (session) { ticket = game.throwDart(round, passport(session), x, y, lucky, DartGame.allowedProvinces(condition(session)), random); }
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
                try {
                    Database.initialize();
                    var result = recommendation.recommend(DartGame.recommendationBody(ticket.get(), condition(session)), session);
                    if (result.candidates().isEmpty()) { fail(req, resp, false, 422, Objects.requireNonNullElse(result.emptyReason(), "조건에 맞는 여행지가 없어요.")); return; }
                } catch (ApiException e) { fail(req, resp, false, e.status, e.getMessage()); return; }
                catch (SQLException e) { fail(req, resp, false, 503, "데이터베이스에 연결할 수 없어요. 잠시 후 다시 골라주세요."); return; }
                session.setAttribute(ROUND, fresh(round.getSpeed()));
                resp.setStatus(303);
                resp.setHeader("Location", req.getContextPath() + "/#result");
            }
            case "/new" -> { session.setAttribute(ROUND, fresh(round.getSpeed())); resp.sendRedirect(req.getContextPath() + "/dart"); }
            case "/speed" -> {
                String speed = Objects.toString(req.getParameter("speed"), "");
                if (DartRound.SPEEDS.contains(speed)) round.setSpeed(speed);
                resp.sendRedirect(req.getContextPath() + "/dart");
            }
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
        req.setAttribute("allowed", allowedMap);
        req.setAttribute("allowedCount", allowed.size());
        req.setAttribute("picked", picked);
        req.setAttribute("round", round);
        req.setAttribute("passport", passport(session));
        req.setAttribute("csrf", session.getAttribute("csrfToken"));
        req.setAttribute("provinceTotal", NationalAreas.ALL.size());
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
        DartRound round = fresh("normal");
        session.setAttribute(ROUND, round);
        return round;
    }
    private static DartRound fresh(String speed) { DartRound round = new DartRound(); round.setSpeed(speed); return round; }
    private static DartPassport passport(HttpSession session) {
        if (session.getAttribute(PASSPORT) instanceof DartPassport passport) return passport;
        DartPassport passport = new DartPassport();
        session.setAttribute(PASSPORT, passport);
        return passport;
    }
    private static JsonObject condition(HttpSession session) {
        return session.getAttribute("tripCondition") instanceof JsonObject condition ? condition : new JsonObject();
    }
    private static double number(String value) {
        try { return Double.parseDouble(Objects.toString(value, "")); }
        catch (NumberFormatException e) { throw new IllegalArgumentException("조준 좌표를 확인해 주세요."); }
    }
}
