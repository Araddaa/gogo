package com.gogo.config;

import jakarta.servlet.*;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import com.gogo.service.RememberMeService;
import jakarta.servlet.http.HttpServletRequest;
import java.sql.SQLException;

/**
 * 모든 응답에 붙이는 기본 보안 헤더.
 *  - 다른 사이트가 이 페이지를 iframe에 넣어 버튼을 누르게 하는 클릭재킹을 막는다(frame-ancestors, X-Frame-Options).
 *  - 파일 형식 추측(nosniff), 다른 사이트로 넘어갈 때 전체 주소가 새지 않게(Referrer-Policy) 한다.
 *    지도 타일 서버(OpenStreetMap)는 출처(Origin) 정도의 Referer를 요구하므로 strict-origin-when-cross-origin을 쓴다.
 *  - 쓰지 않는 기기 권한(카메라·마이크·위치)은 끈다.
 * 스크립트 출처를 묶는 전체 CSP는 인라인 이벤트·지도 라이브러리를 정리한 뒤 붙인다.
 */
@WebFilter("/*")
public class SecurityHeadersFilter implements Filter {
    private final RememberMeService remember;
    public SecurityHeadersFilter(){this(new RememberMeService());}
    SecurityHeadersFilter(RememberMeService remember){this.remember=remember;}
    @Override public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain) throws IOException, ServletException {
        if (response instanceof HttpServletResponse http) {
            http.setHeader("X-Content-Type-Options", "nosniff");
            http.setHeader("X-Frame-Options", "DENY");
            http.setHeader("Content-Security-Policy", "frame-ancestors 'none'; base-uri 'self'; form-action 'self'; object-src 'none'");
            http.setHeader("Referrer-Policy", "strict-origin-when-cross-origin");
            http.setHeader("Permissions-Policy", "camera=(), microphone=(), geolocation=()");
        }
        // Static files never need a login; restoring there turned every CSS/JS/image into a DB lookup.
        if(request instanceof HttpServletRequest req && response instanceof HttpServletResponse resp
                && !req.getRequestURI().startsWith(req.getContextPath()+"/assets/")) {
            // A DB outage must not block pages that work without it (or the error page's own styles):
            // continue as a guest; the cookie is kept, so the login is restored once the DB is back.
            try{remember.restore(req,resp);}
            catch(SQLException e){System.err.println("[remember-me] restore skipped: database unavailable");}
            // Once per login: whether the header shows the admin link.
            AdminAccess.sync(req);
        }
        chain.doFilter(request, response);
    }
}
