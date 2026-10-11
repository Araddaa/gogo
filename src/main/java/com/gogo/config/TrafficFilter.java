package com.gogo.config;

import com.gogo.repository.TrafficRepository;
import com.gogo.service.TrafficStats;
import jakarta.servlet.*;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.annotation.WebListener;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 요청 수·응답 시간·상태를 {@link TrafficStats}에 센다(관리자 콘솔 트래픽 화면).
 * 정적 파일, 관리자 콘솔, 개발자 화면, 오류 화면은 서비스 이용이 아니라서 세지 않는다.
 * 같이 들어 있는 리스너가 5분마다(그리고 서버가 꺼질 때) 시간별 합계를 DB에 더한다.
 */
@WebFilter("/*")
public class TrafficFilter implements Filter {
    static boolean counted(String path) {
        return !(path.startsWith("/assets/") || path.equals("/favicon.ico") || path.equals("/admin") || path.startsWith("/admin/")
                || path.equals("/dev") || path.startsWith("/errors/"));
    }

    @Override public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain) throws IOException, ServletException {
        if (!(request instanceof HttpServletRequest req) || !(response instanceof HttpServletResponse resp)) { chain.doFilter(request, response); return; }
        String path = req.getRequestURI().substring(req.getContextPath().length());
        if (!counted(path)) { chain.doFilter(request, response); return; }
        long started = System.nanoTime();
        int thrown = 0;
        try {
            chain.doFilter(request, response);
        } catch (ApiException e) {
            // ApiFilter (outside this filter) turns it into exactly this status, e.g. 401 for a guest: not a server error.
            thrown = e.status;
            throw e;
        } catch (IOException | ServletException | RuntimeException e) {
            thrown = 500;
            throw e;
        } finally {
            try {
                TrafficStats.INSTANCE.record(path, req.getMethod(), thrown != 0 ? thrown : resp.getStatus(), (System.nanoTime() - started) / 1_000_000,
                        req.getRemoteAddr(), req.getHeader("User-Agent"));
            } catch (RuntimeException ignored) { /* Counting must never break a response. */ }
        }
    }

    /** Saves the hourly totals every 5 minutes and once more on shutdown. */
    @WebListener
    public static final class Flusher implements ServletContextListener {
        private ScheduledExecutorService executor;

        @Override public void contextInitialized(ServletContextEvent event) {
            executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
                Thread thread = new Thread(runnable, "traffic-flush");
                thread.setDaemon(true);
                return thread;
            });
            executor.scheduleWithFixedDelay(Flusher::flush, 5, 5, TimeUnit.MINUTES);
        }

        static void flush() {
            try { TrafficStats.INSTANCE.flush(new TrafficRepository()); }
            catch (Exception e) { System.err.println("[traffic] save postponed: " + e.getClass().getSimpleName()); }
        }

        @Override public void contextDestroyed(ServletContextEvent event) {
            if (executor != null) executor.shutdownNow();
            flush();
        }
    }
}
