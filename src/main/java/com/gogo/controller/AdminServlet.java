package com.gogo.controller;

import com.gogo.config.*;
import com.gogo.model.User;
import com.gogo.repository.AdminRepository;
import com.gogo.repository.TrafficRepository;
import com.gogo.repository.TravelNoteRepository;
import com.gogo.service.DevDashboard;
import com.gogo.service.SchemaCatalog;
import com.gogo.service.TrafficStats;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.*;

/**
 * 관리자 콘솔 (/admin, /admin/traffic, /admin/users, /admin/reports, /admin/system, /admin/features, /admin/logs, /admin/schema).
 * USER_ROLE='ADMIN'인 활성 계정만 열 수 있고, 권한은 요청마다 DB에서 다시 확인한다.
 * 로그인하지 않았으면 로그인 화면으로 보내고, 관리자가 아니면 404로 화면이 있다는 사실도 드러내지 않는다.
 * 작업은 POST /admin/action(+CSRF 토큰) 뒤 303으로 원래 화면에 돌아와 새로고침해도 다시 실행되지 않는다.
 */
@WebServlet(urlPatterns = {"/admin", "/admin/*"})
public class AdminServlet extends HttpServlet {
    private static final String FLASH = "adminFlash";
    /** view -> {page title, one-line description} */
    static final Map<String, String[]> VIEWS = new LinkedHashMap<>();
    static {
        VIEWS.put("dashboard", new String[]{"대시보드", "서비스 전체 현황을 한눈에 봐요."});
        VIEWS.put("traffic", new String[]{"트래픽", "방문자, 페이지뷰, 응답 속도, 많이 본 화면을 봐요. IP 같은 개인정보는 저장하지 않아요."});
        VIEWS.put("users", new String[]{"회원 관리", "회원을 찾고 권한과 계정 상태를 관리해요."});
        VIEWS.put("reports", new String[]{"신고 관리", "게시판·후기 신고를 확인하고 처리해요."});
        VIEWS.put("system", new String[]{"서버 모니터링", "서버와 연결된 서비스의 상태, 오류, 작업을 관리해요."});
        VIEWS.put("features", new String[]{"기능 설정", "서비스 기능을 켜고 꺼요. 저장한 값은 .env보다 우선해요."});
        VIEWS.put("logs", new String[]{"감사 로그", "관리자가 언제 무엇을 바꿨는지 기록해요."});
        VIEWS.put("schema", new String[]{"DB 구조", "테이블 관계도와 테이블·컬럼별 설명을 봐요. 실제 DB와 설계가 다른 곳도 알려 줘요."});
    }
    private static final Set<String> NOTE_STATUSES = Set.of("OPEN", "RESOLVED", "DISMISSED", "ALL");
    private final AdminRepository admins = new AdminRepository();
    private final TravelNoteRepository notes = new TravelNoteRepository();
    private final TrafficRepository traffic = new TrafficRepository();

    @Override protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        String view = view(req.getPathInfo());
        if (view == null) { resp.sendError(404); return; }
        User admin = admin(req, resp);
        if (admin == null) return;
        var session = req.getSession();
        if (session.getAttribute("csrfToken") == null) session.setAttribute("csrfToken", UUID.randomUUID().toString());
        req.setAttribute("csrfToken", session.getAttribute("csrfToken"));
        req.setAttribute("flash", session.getAttribute(FLASH));
        session.removeAttribute(FLASH);
        req.setAttribute("me", admin);
        req.setAttribute("adminView", view);
        req.setAttribute("adminTitle", VIEWS.get(view)[0]);
        req.setAttribute("adminLead", VIEWS.get(view)[1]);
        req.setAttribute("generatedAt", DevDashboard.now());
        req.setAttribute("navErrors", ServerErrorLog.total());
        Map<String, String> config;
        try { config = Database.settings(); } catch (IOException e) { config = Map.of(); }
        try {
            req.setAttribute("navReports", admins.openReports());
            switch (view) {
                case "dashboard" -> {
                    req.setAttribute("services", DevDashboard.services(config));
                    req.setAttribute("overview", admins.overview());
                    var points = new ArrayList<AdminChart.Point>();
                    var days = admins.signups(14);
                    for (int i = 0; i < days.size(); i++) {
                        var d = days.get(i);
                        points.add(new AdminChart.Point(d.today() ? "오늘" : d.label(), d.date() + (d.today() ? " (오늘)" : "") + " · 신규 가입 " + d.count() + "명",
                                d.count(), d.today(), i % 2 == 1 && !d.today()));
                    }
                    req.setAttribute("signupChart", AdminChart.of(points));
                    req.setAttribute("signups", days);
                    req.setAttribute("trafficToday", AdminTraffic.today(traffic, TrafficStats.INSTANCE, AdminTraffic.clock()));
                    req.setAttribute("sessions", SessionRegistry.counts());
                    req.setAttribute("recentUsers", admins.recentUsers(5));
                    req.setAttribute("log", admins.recentLog(6));
                    req.setAttribute("switches", FeatureSwitches.view());
                }
                case "traffic" -> AdminTraffic.load(req, traffic, TrafficStats.INSTANCE, AdminTraffic.clock());
                case "users" -> req.setAttribute("users", admins.users(req.getParameter("filter"), req.getParameter("q"), page(req.getParameter("page"))));
                case "reports" -> {
                    String tab = "review".equals(req.getParameter("tab")) ? "review" : "note";
                    req.setAttribute("tab", tab);
                    req.setAttribute("noteCounts", admins.noteReportCounts());
                    var reviews = admins.reviewReports("review".equals(tab) ? page(req.getParameter("page")) : 1);
                    req.setAttribute("reviewReports", reviews);
                    if ("note".equals(tab)) {
                        String status = Objects.toString(req.getParameter("status"), "OPEN");
                        if (!NOTE_STATUSES.contains(status)) status = "OPEN";
                        req.setAttribute("status", status);
                        try { req.setAttribute("noteReports", notes.reports(admin.userId(), status, page(req.getParameter("page")))); }
                        catch (SQLException e) { if (!(e.getErrorCode() == 1146)) throw e; }
                    }
                }
                case "system" -> {
                    req.setAttribute("dev", DevDashboard.snapshot(config, getServletContext().getServerInfo()));
                    req.setAttribute("backfill", FoodInfoBackfillScheduler.status());
                }
                case "features" -> {
                    req.setAttribute("switches", FeatureSwitches.view());
                    req.setAttribute("settings", DevDashboard.settings(config));
                }
                case "schema" -> {
                    // The descriptions come from the classpath, so they show even when the database is down.
                    req.setAttribute("schema", SchemaCatalog.catalog());
                    req.setAttribute("schemaJson", SchemaCatalog.json(null));
                    var report = SchemaCatalog.inspect();
                    req.setAttribute("schemaReport", report);
                    req.setAttribute("schemaBytes", SchemaCatalog.size(report.bytes()));
                    req.setAttribute("schemaJson", SchemaCatalog.json(report));
                }
                case "logs" -> {
                    req.setAttribute("logs", admins.logs(req.getParameter("type"), page(req.getParameter("page"))));
                    req.setAttribute("actionLabels", AdminRepository.actionLabels());
                }
                default -> { }
            }
        } catch (SQLException e) {
            req.setAttribute("dbError", true);
        }
        resp.setHeader("Cache-Control", "no-store");
        resp.setHeader("X-Robots-Tag", "noindex, nofollow");
        req.getRequestDispatcher("/WEB-INF/views/admin/" + view + ".jsp").forward(req, resp);
    }

    @Override protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        req.setCharacterEncoding("UTF-8");
        if (!"/action".equals(req.getPathInfo())) { resp.sendError(404); return; }
        User admin = admin(req, resp);
        if (admin == null) return;
        var session = req.getSession(false);
        String back = back(req);
        if (!Objects.equals(session.getAttribute("csrfToken"), req.getParameter("_csrf"))) {
            flash(session, false, "세션이 만료됐어요. 새로고침 후 다시 시도해 주세요.");
            redirect(req, resp, back);
            return;
        }
        try {
            flash(session, true, perform(req, admin));
        } catch (ApiException e) {
            flash(session, false, e.getMessage());
        } catch (SQLException e) {
            flash(session, false, "데이터베이스에 연결할 수 없어 처리하지 못했어요. 잠시 후 다시 시도해 주세요.");
        }
        redirect(req, resp, back);
    }

    /** Runs one admin action and returns the message shown after the redirect. */
    private String perform(HttpServletRequest req, User admin) throws SQLException {
        String action = Objects.toString(req.getParameter("action"), "");
        switch (action) {
            case "SWITCH" -> {
                String key = Objects.toString(req.getParameter("key"), "");
                var sw = FeatureSwitches.find(key);
                if (sw == null) throw new ApiException(400, "바꿀 수 없는 설정이에요.");
                String value = Objects.toString(req.getParameter("value"), "");
                Boolean on = switch (value) { case "on" -> true; case "off" -> false; case "default" -> null; default -> throw new ApiException(400, "설정 값을 확인해 주세요."); };
                FeatureSwitches.set(key, on, admin.userId());
                String text = on == null ? ".env 값으로 되돌림" : on ? "켬" : "끔";
                log(admin.userId(), action, sw.label() + " · " + text);
                return sw.label() + ": " + text + ".";
            }
            case "RELOAD_SETTINGS" -> {
                FeatureSwitches.reload();
                log(admin.userId(), action, "");
                return "저장된 기능 설정을 다시 읽었어요. (.env는 요청마다 새로 읽어요)";
            }
            case "CLEAR_ERRORS" -> {
                long total = ServerErrorLog.total();
                ServerErrorLog.clear();
                log(admin.userId(), action, total + "건");
                return "서버 오류 기록을 비웠어요.";
            }
            case "RUN_BACKFILL" -> {
                if (!FoodInfoBackfillScheduler.startNow()) throw new ApiException(409, "음식점 정보를 이미 채우는 중이에요.");
                log(admin.userId(), action, "");
                return "음식점 정보 채우기를 시작했어요. 몇 분 뒤 새로고침하면 결과가 보여요.";
            }
            case "NOTE_REPORT", "NOTE_VISIBILITY" -> { return moderate(req, admin, action); }
            case "USER_ROLE", "USER_ACTIVE", "USER_LOGOUT" -> { return member(req, admin, action); }
            default -> throw new ApiException(400, "알 수 없는 작업이에요.");
        }
    }

    /** Travel-note report decisions and post visibility, through the board's own moderation rules. */
    private String moderate(HttpServletRequest req, User admin, String action) throws SQLException {
        long post = id(req.getParameter("postId"), "게시글을 확인해 주세요.");
        String note = Objects.toString(req.getParameter("note"), "").strip();
        if (note.isEmpty() || note.length() > 500) throw new ApiException(400, "처리 메모를 1~500자로 입력해 주세요.");
        if ("NOTE_REPORT".equals(action)) {
            long report = id(req.getParameter("reportId"), "신고를 확인해 주세요.");
            String status = Objects.toString(req.getParameter("status"), "");
            if (!Set.of("OPEN", "RESOLVED", "DISMISSED").contains(status)) throw new ApiException(400, "처리 상태를 확인해 주세요.");
            notes.moderate(admin.userId(), post, "REPORT_STATUS", report, status, note);
            String label = switch (status) { case "RESOLVED" -> "처리 완료"; case "DISMISSED" -> "반려"; default -> "접수로 되돌림"; };
            log(admin.userId(), "REPORT", "신고 #" + report + " → " + label + " · " + note);
            return "신고 #" + report + "을(를) " + label + "했어요.";
        }
        boolean hide = "HIDE".equals(req.getParameter("operation"));
        if (!hide && !"RESTORE".equals(req.getParameter("operation"))) throw new ApiException(400, "관리 동작을 확인해 주세요.");
        notes.moderate(admin.userId(), post, hide ? "HIDE" : "RESTORE", null, "", note);
        log(admin.userId(), "REPORT", "게시글 #" + post + (hide ? " 숨김" : " 공개로 복구") + " · " + note);
        return "게시글 #" + post + "을(를) " + (hide ? "숨겼어요." : "다시 공개했어요.");
    }

    private String member(HttpServletRequest req, User admin, String action) throws SQLException {
        long id = id(req.getParameter("userId"), "회원을 확인해 주세요.");
        // An admin cannot lock themselves out; another admin has to do it.
        if (id == admin.userId()) throw new ApiException(400, "내 계정의 권한과 상태는 여기서 바꿀 수 없어요.");
        var target = admins.user(id);
        String who = target.nickname() + " (@" + target.loginId() + ")";
        switch (action) {
            case "USER_ROLE" -> {
                boolean makeAdmin = "ADMIN".equals(req.getParameter("role"));
                if (!makeAdmin && !"USER".equals(req.getParameter("role"))) throw new ApiException(400, "권한을 확인해 주세요.");
                if (makeAdmin && !target.active()) throw new ApiException(400, "비활성 계정은 관리자로 지정할 수 없어요.");
                admins.setRole(id, makeAdmin);
                SessionRegistry.setUserAttribute(id, AdminAccess.SESSION_KEY, makeAdmin);
                log(admin.userId(), action, who + " → " + (makeAdmin ? "관리자" : "일반 회원"));
                return who + "님을 " + (makeAdmin ? "관리자로 지정했어요." : "일반 회원으로 바꿨어요.");
            }
            case "USER_ACTIVE" -> {
                boolean active = "true".equals(req.getParameter("active"));
                admins.setActive(id, active);
                if (!active) SessionRegistry.invalidateUserSessions(id, null);
                log(admin.userId(), action, who + " → " + (active ? "다시 활성화" : "비활성화"));
                return who + "님 계정을 " + (active ? "다시 활성화했어요." : "비활성화했어요. 접속 중이던 세션도 끊었어요.");
            }
            default -> {
                admins.revokeRememberedLogins(id);
                SessionRegistry.invalidateUserSessions(id, null);
                log(admin.userId(), action, who);
                return who + "님을 모든 기기에서 로그아웃시켰어요.";
            }
        }
    }

    /** The action already happened; a failed log entry must not report it as failed. */
    private void log(long adminId, String action, String detail) {
        try { admins.log(adminId, action, detail); }
        catch (SQLException e) { System.err.println("[admin] action log skipped: " + e.getClass().getSimpleName()); }
    }

    /** The signed-in admin, or null after a response was sent (login redirect, 404 or 503). */
    private User admin(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        var session = req.getSession(false);
        User user = session == null ? null : (User) session.getAttribute("user");
        if (user == null) {
            resp.sendRedirect(req.getContextPath() + "/#archive");
            return null;
        }
        try {
            Database.initialize();
            boolean admin = admins.isAdmin(user.userId());
            session.setAttribute(AdminAccess.SESSION_KEY, admin);
            if (!admin) { resp.sendError(404); return null; }
            return user;
        } catch (SQLException e) {
            resp.sendError(503);
            return null;
        }
    }

    static String view(String pathInfo) {
        if (pathInfo == null || pathInfo.equals("/")) return "dashboard";
        String name = pathInfo.substring(1);
        return !name.equals("dashboard") && VIEWS.containsKey(name) ? name : null;
    }

    private static long id(String raw, String message) {
        try { long id = Long.parseLong(Objects.toString(raw, "")); if (id > 0) return id; } catch (NumberFormatException ignored) { }
        throw new ApiException(400, message);
    }

    private static int page(String raw) {
        try { return Math.max(1, Math.min(Integer.parseInt(raw), 100_000)); } catch (RuntimeException e) { return 1; }
    }

    /** Back to the page, filters and anchor the form was posted from; only known views and parameters are kept. */
    static String back(HttpServletRequest req) {
        String view = Objects.toString(req.getParameter("view"), "dashboard");
        if (!VIEWS.containsKey(view)) view = "dashboard";
        var query = new StringJoiner("&");
        for (String key : List.of("filter", "q", "tab", "status", "type", "page")) {
            String value = Objects.toString(req.getParameter(key), "").strip();
            if (value.isEmpty() || value.length() > 50 || ("page".equals(key) && "1".equals(value))) continue;
            query.add(key + "=" + URLEncoder.encode(value, StandardCharsets.UTF_8));
        }
        String anchor = Objects.toString(req.getParameter("anchor"), "");
        return (view.equals("dashboard") ? "" : "/" + view) + (query.length() == 0 ? "" : "?" + query)
                + (anchor.matches("[a-z0-9-]{1,40}") ? "#" + anchor : "");
    }

    private static void flash(HttpSession session, boolean ok, String message) {
        session.setAttribute(FLASH, Map.of("ok", ok, "message", message));
    }

    private static void redirect(HttpServletRequest req, HttpServletResponse resp, String back) {
        resp.setStatus(303);
        resp.setHeader("Location", req.getContextPath() + "/admin" + back);
    }
}
