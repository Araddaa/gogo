package com.gogo.controller;

import com.gogo.config.DatabaseConfig;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

@WebServlet("/api/health/db")
public class DatabaseHealthServlet extends HttpServlet {
    /** 로그인 없이 부를 수 있는 주소라, 요청마다 DB 연결을 새로 열면 연속 호출로 DB 연결 수를 다 쓸 수 있다. 결과를 10초 동안 재사용한다. */
    private static final long CACHE_MILLIS = 10_000;
    private static long checkedAt;
    private static boolean healthy;

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setContentType("application/json;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        boolean ok = check();
        if (!ok) response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        response.getWriter().write(ok ? "{\"status\":\"ok\",\"database\":\"connected\"}" : "{\"status\":\"error\",\"database\":\"unavailable\"}");
    }

    private synchronized boolean check() {
        long now = System.currentTimeMillis();
        if (now - checkedAt < CACHE_MILLIS) return healthy;
        try (Connection connection = DatabaseConfig.getConnection();
             Statement statement = connection.createStatement()) {
            statement.execute("SELECT 1");
            healthy = true;
        } catch (SQLException | IllegalStateException exception) {
            log("Database health check failed: " + exception.getClass().getSimpleName());
            healthy = false;
        }
        checkedAt = System.currentTimeMillis();
        return healthy;
    }
}
