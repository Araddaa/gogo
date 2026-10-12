package com.gogo.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ServerErrorFilterTest {
    @BeforeEach void reset() { ServerErrorLog.clear(); }

    private static HttpServletRequest request(String uri, Map<String, Object> attributes) {
        return (HttpServletRequest) Proxy.newProxyInstance(ServerErrorFilterTest.class.getClassLoader(), new Class<?>[]{HttpServletRequest.class}, (proxy, method, args) ->
            switch (method.getName()) {
                case "getMethod" -> "POST";
                case "getRequestURI" -> uri;
                case "getContextPath" -> "/gogo";
                case "getAttribute" -> attributes.get((String) args[0]);
                case "setAttribute" -> { attributes.put((String) args[0], args[1]); yield null; }
                default -> throw new AssertionError("Unexpected request operation: " + method.getName());
            });
    }

    private static void run(String uri, int status, FilterChain chain) throws Exception {
        var response = (HttpServletResponse) Proxy.newProxyInstance(ServerErrorFilterTest.class.getClassLoader(), new Class<?>[]{HttpServletResponse.class}, (proxy, method, args) -> {
            if (method.getName().equals("getStatus")) return status;
            throw new AssertionError("Unexpected response operation: " + method.getName());
        });
        new ServerErrorFilter().doFilter(request(uri, new HashMap<>()), response, chain);
    }

    @Test void requestsEndingIn5xxAreRecordedWithoutClientErrorsOrErrorPagePreviews() throws Exception {
        run("/gogo/api/travel-notes", 503, (req, resp) -> {});
        run("/gogo/no-such-page", 404, (req, resp) -> {});
        run("/gogo/home", 200, (req, resp) -> {});
        run("/gogo/errors/500", 500, (req, resp) -> {});
        assertEquals(1, ServerErrorLog.total());
        var entry = ServerErrorLog.recent().get(0);
        assertEquals(503, entry.status());
        assertEquals("POST", entry.method());
        assertEquals("/gogo/api/travel-notes", entry.path());
        assertEquals("", entry.type());
    }

    @Test void anExceptionPassingThroughIsLeftToWhoeverHandlesIt() {
        // ApiFilter may still answer 401/403 for an ApiException; a real 500 is recorded by ErrorServlet.
        assertThrows(ApiException.class, () -> run("/gogo/api/shared-trips", 200, (req, resp) -> { throw new ApiException(401, "로그인"); }));
        assertEquals(0, ServerErrorLog.total());
    }

    @Test void oneRequestIsRecordedOnceWithItsRootExceptionTypeOnly() {
        var request = request("/gogo/route", new HashMap<>());
        ServerErrorLog.record(request, 500, "/gogo/route", new jakarta.servlet.ServletException(new IllegalStateException("password=secret")));
        ServerErrorLog.record(request, 500, "/gogo/route", null);
        assertEquals(1, ServerErrorLog.total());
        assertEquals("IllegalStateException", ServerErrorLog.recent().get(0).type());
        assertFalse(ServerErrorLog.recent().get(0).toString().contains("secret"));
    }

    @Test void onlyTheNewestFiftyAreKeptAndLongPathsAreCut() throws Exception {
        for (int i = 0; i < 60; i++) run("/gogo/p" + i, 500, (req, resp) -> {});
        assertEquals(60, ServerErrorLog.total());
        assertEquals(ServerErrorLog.CAPACITY, ServerErrorLog.recent().size());
        assertEquals("/gogo/p59", ServerErrorLog.recent().get(0).path());
        run("/gogo/" + "x".repeat(300), 500, (req, resp) -> {});
        assertEquals(121, ServerErrorLog.recent().get(0).path().length());
    }
}
