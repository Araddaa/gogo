package com.gogo.config;

import com.gogo.model.User;
import com.gogo.repository.AdminRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.sql.SQLException;

/**
 * 로그인한 사람이 관리자인지를 세션에 한 번만 기억해서, 메뉴에 '관리' 링크를 보여줄지 정한다.
 * 이 값은 화면 표시용일 뿐이다: 관리자 화면과 관리 작업은 매번 DB의 USER_ROLE을 다시 확인한다.
 */
public final class AdminAccess {
    public static final String SESSION_KEY = "admin";
    private static volatile long retryAt;
    private AdminAccess() {}

    /** Fills the session flag once per login. A DB outage hides the link for now and is retried a minute later. */
    public static void sync(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) return;
        try {
            if (!(session.getAttribute("user") instanceof User user) || session.getAttribute(SESSION_KEY) != null) return;
            refresh(session, user.userId());
        } catch (IllegalStateException ignored) { /* Session expired meanwhile. */ }
    }

    /** Re-reads the role right after login. Never fails the caller. */
    public static boolean refresh(HttpSession session, long userId) {
        if (System.currentTimeMillis() < retryAt) return false;
        try {
            boolean admin = new AdminRepository().isAdmin(userId);
            session.setAttribute(SESSION_KEY, admin);
            return admin;
        } catch (SQLException | RuntimeException e) {
            retryAt = System.currentTimeMillis() + 60_000;
            return false;
        }
    }
}
