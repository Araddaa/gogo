package com.gogo.controller;

import com.gogo.config.*;
import com.gogo.model.TarotArtStyle;
import com.gogo.model.TarotReading;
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
 * 여행 타로 (JSP 페이지). 78장 덱을 서버 세션에 두고 실제 타로 순서대로 진행한다.
 * GET  /tarot              테이블(덱·더미·부채꼴·스프레드)을 JSP로 렌더링
 * POST /tarot/shuffle      한 번 섞기
 * POST /tarot/split        세 더미로 떼기          POST /tarot/cut   pile=0~2 를 맨 위로
 * POST /tarot/draw         pos=0~77 자리의 카드를 뽑아 다음 칸에 엎어 두기
 * POST /tarot/flip         slot=1~3 뒤집기 (순서대로)
 * POST /tarot/reversals    on=1/0 역방향 읽기
 * POST /tarot/style        style=classic/cute 카드 그림 선택 (진행 상태 유지)
 * POST /tarot/choose       다 읽은 세 장으로 추천을 만들고 추천 결과 화면으로 이동
 * POST /tarot/new          새로 시작
 * fetch 요청(X-Requested-With: fetch)이면 바뀐 테이블 조각(tarot-table.jsp)을, 폼 제출이면 /tarot로 되돌린다(PRG). 모든 POST는 _csrf를 확인한다.
 */
@WebServlet(urlPatterns = {"/tarot", "/tarot/*"})
public class TarotServlet extends HttpServlet {
    private static final String FLASH = "tarotFlash";
    private static final String STYLE_CHANGED = "tarotStyleChanged";
    private final RecommendationService recommendation = new RecommendationService();
    private final SecureRandom random = new SecureRandom();

    @Override protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (req.getPathInfo() != null && !"/".equals(req.getPathInfo())) { resp.sendError(404); return; }
        HttpSession session = req.getSession();
        if (session.getAttribute("csrfToken") == null) session.setAttribute("csrfToken", UUID.randomUUID().toString());
        Object flash = session.getAttribute(FLASH);
        session.removeAttribute(FLASH);
        req.setAttribute("styleChanged", Boolean.TRUE.equals(session.getAttribute(STYLE_CHANGED)));
        session.removeAttribute(STYLE_CHANGED);
        prepare(req, session);
        req.setAttribute("flash", flash);
        resp.setHeader("Cache-Control", "no-store");
        req.getRequestDispatcher("/WEB-INF/views/tarot.jsp").forward(req, resp);
    }

    @Override protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        req.setCharacterEncoding("UTF-8");
        HttpSession session = req.getSession(false);
        boolean fetch = "fetch".equals(req.getHeader("X-Requested-With"));
        String token = session == null ? null : (String) session.getAttribute("csrfToken");
        if (token == null || !token.equals(req.getParameter("_csrf"))) { fail(req, resp, fetch, 403, "세션이 만료됐어요. 새로고침 후 다시 시작해 주세요."); return; }
        String action = Objects.toString(req.getPathInfo(), "");
        TarotReading reading = reading(session);
        String message;
        try {
            synchronized (session) {
                message = switch (action) {
                    case "/shuffle" -> { TarotGame.shuffle(reading, random); yield "카드를 섞었어요. (" + reading.getShuffles() + "번째) 마음이 가라앉을 때까지 더 섞어도 좋아요."; }
                    case "/split" -> { TarotGame.split(reading, random); yield "덱을 세 더미로 나눴어요. 마음이 가는 더미를 맨 위로 올려 주세요."; }
                    case "/cut" -> { TarotGame.cut(reading, integer(req, "pile") - 1); yield "덱을 모아 78장을 펼쳤어요. 마음이 가는 카드 세 장을 차례로 뽑아 주세요."; }
                    case "/draw" -> {
                        int slot = TarotGame.draw(reading, integer(req, "pos"));
                        yield slot + 1 < TarotReading.SPREAD ? (slot + 1) + "번째 카드를 엎어 두었어요. " + (TarotReading.SPREAD - slot - 1) + "장 더 뽑아 주세요."
                            : "세 장을 모두 뽑았어요. 첫 번째 카드부터 뒤집어 보세요.";
                    }
                    case "/flip" -> {
                        int slot = integer(req, "slot") - 1;
                        var card = TarotGame.flip(reading, slot);
                        var view = reading.getSlots().get(slot);
                        yield view.getTitle() + ": " + card.getName() + (view.isReversed() ? " 역방향" : " 정방향") + " · " + view.getKeyword()
                            + (reading.isComplete() ? ". 세 장의 이야기가 모두 펼쳐졌어요." : "");
                    }
                    case "/reversals" -> { boolean on = "1".equals(req.getParameter("on")); TarotGame.reversals(reading, on); yield on ? "역방향도 읽어요." : "모든 카드를 정방향으로 읽어요."; }
                    case "/style" -> {
                        TarotArtStyle style = TarotArtStyle.fromParameter(req.getParameter("style"));
                        session.setAttribute(TarotArtStyle.SESSION_KEY, style);
                        yield style.getLabel() + " 그림을 골랐어요. 뽑은 카드와 해석은 그대로예요.";
                    }
                    case "/new" -> { session.setAttribute(TarotReading.SESSION_KEY, TarotGame.newReading(random)); yield "새 덱을 준비했어요. 카드를 섞어 주세요."; }
                    case "/choose" -> null;
                    default -> throw new NoSuchElementException();
                };
            }
        } catch (NoSuchElementException e) { resp.sendError(404); return; }
        catch (IllegalArgumentException | IllegalStateException e) { fail(req, resp, fetch, 409, e.getMessage()); return; }

        if (action.equals("/choose")) { choose(req, resp, session, reading); return; }
        boolean styleChanged = action.equals("/style");
        if (!fetch) {
            session.setAttribute(FLASH, message);
            session.setAttribute(STYLE_CHANGED, styleChanged);
            resp.sendRedirect(req.getContextPath() + "/tarot" + (styleChanged ? "#tr-art-style" : ""));
            return;
        }
        prepare(req, session);
        req.setAttribute("styleChanged", styleChanged);
        req.setAttribute("flash", message);
        resp.setHeader("Cache-Control", "no-store");
        req.getRequestDispatcher("/WEB-INF/views/tarot-table.jsp").forward(req, resp);
    }

    private void choose(HttpServletRequest req, HttpServletResponse resp, HttpSession session, TarotReading reading) throws IOException {
        if (!reading.isComplete()) { fail(req, resp, false, 409, "세 장을 모두 뒤집은 뒤 여행지를 찾을 수 있어요."); return; }
        try {
            Database.initialize();
            var result = recommendation.recommend(TarotGame.recommendationBody(reading, condition(session)), session);
            if (result.candidates().isEmpty()) { fail(req, resp, false, 422, Objects.requireNonNullElse(result.emptyReason(), "조건에 맞는 여행지가 없어요.")); return; }
        } catch (ApiException e) { fail(req, resp, false, e.status, e.getMessage()); return; }
        catch (SQLException e) { fail(req, resp, false, 503, "데이터베이스에 연결할 수 없어요. 잠시 후 다시 시도해 주세요."); return; }
        session.setAttribute(TarotReading.SESSION_KEY, TarotGame.newReading(random));
        resp.setStatus(303);
        resp.setHeader("Location", req.getContextPath() + "/#result");
    }

    /** JSP가 쓰는 공통 모델. 카드 정보는 뒤집은 칸에서만 나간다. */
    private void prepare(HttpServletRequest req, HttpSession session) {
        TarotReading reading = reading(session);
        req.setAttribute("reading", reading);
        req.setAttribute("csrf", session.getAttribute("csrfToken"));
        req.setAttribute("artStyle", TarotArtStyle.fromSession(session.getAttribute(TarotArtStyle.SESSION_KEY)));
        req.setAttribute("artStyles", TarotArtStyle.values());
        if (reading.isComplete()) {
            req.setAttribute("insights", TarotGame.insights(reading));
            req.setAttribute("themeLabels", TarotGame.themes(reading).stream().map(TravelRules.LABELS::get).toList());
        }
    }

    private void fail(HttpServletRequest req, HttpServletResponse resp, boolean fetch, int status, String message) throws IOException {
        if (fetch) {
            resp.setStatus(status);
            resp.setContentType("text/plain;charset=UTF-8");
            resp.getWriter().write(message);
            return;
        }
        req.getSession().setAttribute(FLASH, message);
        resp.sendRedirect(req.getContextPath() + "/tarot");
    }

    private TarotReading reading(HttpSession session) {
        if (session.getAttribute(TarotReading.SESSION_KEY) instanceof TarotReading reading) return reading;
        TarotReading reading = TarotGame.newReading(random);
        session.setAttribute(TarotReading.SESSION_KEY, reading);
        return reading;
    }
    private static JsonObject condition(HttpSession session) {
        return session.getAttribute("tripCondition") instanceof JsonObject condition ? condition : new JsonObject();
    }
    private static int integer(HttpServletRequest req, String name) {
        try { return Integer.parseInt(Objects.toString(req.getParameter(name), "")); }
        catch (NumberFormatException e) { throw new IllegalArgumentException("선택한 카드를 확인해 주세요."); }
    }
}
