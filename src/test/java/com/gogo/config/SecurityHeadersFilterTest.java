package com.gogo.config;

import com.gogo.model.User;
import com.gogo.service.RememberMeService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.lang.reflect.Proxy;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SecurityHeadersFilterTest {
    /** A database that is down: every lookup fails. */
    private static final class DownStore implements RememberMeService.Store {
        int lookups;
        public void save(String hash, long userId, String passwordHash, long expiresAt) throws SQLException { throw new SQLException(); }
        public User find(String hash, long now) throws SQLException { lookups++; throw new SQLException(); }
        public void delete(String hash) throws SQLException { throw new SQLException(); }
        public Map<String, Integer> preferences(long userId) throws SQLException { throw new SQLException(); }
    }

    private static final class Exchange {
        final Map<String, String> headers = new HashMap<>();
        Integer error;
        boolean passed;

        void run(DownStore store, String uri) throws Exception {
            var cookie = new Cookie(RememberMeService.COOKIE_NAME, "A".repeat(43));
            var request = (HttpServletRequest) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{HttpServletRequest.class}, (proxy, method, args) ->
                switch (method.getName()) {
                    case "getMethod" -> "GET";
                    case "getRequestURI" -> uri;
                    case "getContextPath" -> "/gogo";
                    case "getCookies" -> new Cookie[]{cookie};
                    case "getSession" -> null;
                    default -> throw new AssertionError("Unexpected request operation: " + method.getName());
                });
            var response = (HttpServletResponse) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{HttpServletResponse.class}, (proxy, method, args) -> {
                switch (method.getName()) {
                    case "setHeader" -> headers.put((String) args[0], (String) args[1]);
                    case "sendError" -> error = (Integer) args[0];
                    default -> throw new AssertionError("Unexpected response operation: " + method.getName());
                }
                return null;
            });
            FilterChain chain = (req, resp) -> passed = true;
            new SecurityHeadersFilter(new RememberMeService(store, () -> 1_000L)).doFilter(request, response, chain);
        }
    }

    @Test void databaseOutageContinuesAsGuestInsteadOfBlockingThePage() throws Exception {
        for (String uri : new String[]{"/gogo/tarot", "/gogo/api/session"}) {
            var store = new DownStore();
            var exchange = new Exchange();
            exchange.run(store, uri);
            assertEquals(1, store.lookups, uri);
            assertNull(exchange.error, uri);
            assertTrue(exchange.passed, uri);
            assertEquals("DENY", exchange.headers.get("X-Frame-Options"));
        }
    }

    @Test void staticFilesNeverTouchTheDatabase() throws Exception {
        for (String uri : new String[]{"/gogo/assets/css/app.css", "/gogo/assets/css/error.css", "/gogo/assets/images/favicon.svg"}) {
            var store = new DownStore();
            var exchange = new Exchange();
            exchange.run(store, uri);
            assertEquals(0, store.lookups, uri);
            assertTrue(exchange.passed, uri);
            assertEquals("nosniff", exchange.headers.get("X-Content-Type-Options"));
        }
    }
}
