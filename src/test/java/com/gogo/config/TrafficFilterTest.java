package com.gogo.config;

import com.gogo.service.TrafficStats;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.lang.reflect.Proxy;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TrafficFilterTest {
    private static HttpServletRequest request(String uri) {
        return (HttpServletRequest) Proxy.newProxyInstance(TrafficFilterTest.class.getClassLoader(), new Class<?>[]{HttpServletRequest.class}, (proxy, method, args) ->
            switch (method.getName()) {
                case "getRequestURI" -> uri;
                case "getContextPath" -> "/gogo";
                case "getMethod" -> "GET";
                case "getRemoteAddr" -> "127.0.0.1";
                case "getHeader" -> "Mozilla/5.0";
                default -> throw new AssertionError("Unexpected request operation: " + method.getName());
            });
    }

    private static HttpServletResponse response(int status) {
        return (HttpServletResponse) Proxy.newProxyInstance(TrafficFilterTest.class.getClassLoader(), new Class<?>[]{HttpServletResponse.class}, (proxy, method, args) -> {
            if (method.getName().equals("getStatus")) return status;
            throw new AssertionError("Unexpected response operation: " + method.getName());
        });
    }

    @Test void anApiErrorThatApiFilterAnswersIsCountedWithItsOwnStatus() throws Exception {
        var before = TrafficStats.INSTANCE.sinceStart();
        FilterChain guest = (req, resp) -> { throw new ApiException(401, "로그인이 필요합니다."); };
        assertThrows(ApiException.class, () -> new TrafficFilter().doFilter(request("/gogo/api/shared-trips"), response(200), guest));
        var after = TrafficStats.INSTANCE.sinceStart();
        assertEquals(before.errors4xx() + 1, after.errors4xx());
        assertEquals(before.errors5xx(), after.errors5xx(), "a 401 is not a server error");

        FilterChain broken = (req, resp) -> { throw new IllegalStateException(); };
        assertThrows(IllegalStateException.class, () -> new TrafficFilter().doFilter(request("/gogo/route"), response(200), broken));
        assertEquals(after.errors5xx() + 1, TrafficStats.INSTANCE.sinceStart().errors5xx());
    }

    @Test void consoleAndStaticFilesAreNotCounted() {
        for (String path : new String[]{"/assets/css/app.css", "/admin", "/admin/traffic", "/dev", "/errors/500", "/favicon.ico"})
            assertFalse(TrafficFilter.counted(path), path);
        for (String path : new String[]{"/", "/tarot", "/api/session", "/administrator", "/devices"})
            assertTrue(TrafficFilter.counted(path), path);
    }
}
