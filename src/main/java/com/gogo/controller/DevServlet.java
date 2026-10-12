package com.gogo.controller;

import com.gogo.config.Database;
import com.gogo.service.DevDashboard;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Map;

/**
 * 개발자 화면 (GET /dev). 서버 PC에서 직접 접속할 때만 열린다.
 * 프록시를 거친 요청은 원격 주소가 127.0.0.1로 보여도 막고, GOGO_DEV_DASHBOARD=false면 끈다.
 * 그 밖에는 404로 화면이 있다는 사실도 드러내지 않는다.
 */
@WebServlet("/dev")
public class DevServlet extends HttpServlet {
    private static final List<String> PROXY_HEADERS = List.of("Forwarded", "X-Forwarded-For", "X-Forwarded-Host", "X-Real-IP");

    @Override protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        Map<String, String> config;
        try { config = Database.settings(); } catch (IOException e) { config = Map.of(); }
        if (!allowed(req, config)) { resp.sendError(404); return; }
        resp.setHeader("Cache-Control", "no-store");
        resp.setHeader("X-Robots-Tag", "noindex, nofollow");
        req.setAttribute("dev", DevDashboard.snapshot(config, getServletContext().getServerInfo()));
        req.getRequestDispatcher("/WEB-INF/views/dev.jsp").forward(req, resp);
    }

    static boolean allowed(HttpServletRequest req, Map<String, String> config) {
        if ("false".equalsIgnoreCase(config.getOrDefault("GOGO_DEV_DASHBOARD", "").strip())) return false;
        for (String header : PROXY_HEADERS) if (req.getHeader(header) != null) return false;
        String remote = req.getRemoteAddr();
        if (remote == null) return false;
        if (remote.startsWith("[") && remote.endsWith("]")) remote = remote.substring(1, remote.length() - 1);
        // Only IP literals are accepted, so no name lookup happens here.
        if (!remote.matches("[0-9.]+|[0-9a-fA-F:]+")) return false;
        try { return InetAddress.getByName(remote).isLoopbackAddress(); }
        catch (UnknownHostException e) { return false; }
    }
}
