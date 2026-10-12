package com.gogo.config;

import jakarta.servlet.*;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.sql.SQLException;
import java.util.Map;

@WebFilter("/api/*")
public class ApiFilter implements Filter {
    @Override public void doFilter(ServletRequest input, ServletResponse output, FilterChain chain) throws IOException, ServletException {
        var request = (HttpServletRequest) input;
        var response = (HttpServletResponse) output;
        request.setCharacterEncoding("UTF-8");
        response.setContentType("application/json;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        try {
            if (!request.getMethod().equals("GET") && !request.getMethod().equals("HEAD")) {
                var session = request.getSession(false);
                String token = session == null ? null : (String) session.getAttribute("csrfToken");
                if (token == null || !token.equals(request.getHeader("X-CSRF-Token"))) throw new ApiException(403, "세션이 만료되었어요. 새로고침 후 다시 시도해 주세요.");
            }
            chain.doFilter(input, output);
        } catch (ApiException e) {
            if (e.status >= 500) ServerErrorLog.record(request, e.status, request.getRequestURI(), e);
            response.setStatus(e.status);
            response.getWriter().write(Json.GSON.toJson(Map.of("message", e.getMessage())));
        }
    }
    public static void databaseError(HttpServletResponse response, SQLException e) throws IOException {
        // Never expose credentials, driver URLs, SQL text or user data to the client/logs.
        response.setStatus(503);
        response.getWriter().write(Json.GSON.toJson(Map.of("message", "데이터베이스에 연결할 수 없습니다. 잠시 후 다시 시도해 주세요.", "code", "DATABASE_UNAVAILABLE")));
    }
}
