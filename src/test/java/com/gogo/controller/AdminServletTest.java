package com.gogo.controller;

import jakarta.servlet.http.HttpServletRequest;
import java.lang.reflect.Proxy;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AdminServletTest {
    private static HttpServletRequest form(Map<String, String> params) {
        return (HttpServletRequest) Proxy.newProxyInstance(AdminServletTest.class.getClassLoader(), new Class<?>[]{HttpServletRequest.class}, (proxy, method, args) ->
            switch (method.getName()) {
                case "getParameter" -> params.get((String) args[0]);
                default -> throw new AssertionError("Unexpected request operation: " + method.getName());
            });
    }

    @Test void onlyKnownPagesAreServed() {
        assertEquals("dashboard", AdminServlet.view(null));
        assertEquals("dashboard", AdminServlet.view("/"));
        assertEquals("users", AdminServlet.view("/users"));
        assertEquals("logs", AdminServlet.view("/logs"));
        assertEquals("schema", AdminServlet.view("/schema"));
        assertNull(AdminServlet.view("/dashboard"), "the dashboard has one address: /admin");
        assertNull(AdminServlet.view("/action"));
        assertNull(AdminServlet.view("/../dev"));
        assertNull(AdminServlet.view("/users/1"));
    }

    @Test void redirectKeepsOnlyKnownViewsParametersAndAnchors() {
        assertEquals("/users?filter=inactive&q=%EC%97%AC%ED%96%89+%25&page=2",
                AdminServlet.back(form(Map.of("view", "users", "filter", "inactive", "q", "여행 %", "page", "2"))));
        assertEquals("", AdminServlet.back(form(Map.of("view", "https://evil.example"))));
        assertEquals("/system#jobs", AdminServlet.back(form(Map.of("view", "system", "page", "1", "anchor", "jobs"))));
        assertEquals("/system", AdminServlet.back(form(Map.of("view", "system", "anchor", "x\"><script>"))));
        assertEquals("/reports?tab=review", AdminServlet.back(form(Map.of("view", "reports", "tab", "review", "q", "x".repeat(51)))));
    }

    @Test void chartAxisIsEvenAndCoversThePeak() {
        assertEquals(4, AdminChart.niceMax(0));
        assertEquals(4, AdminChart.niceMax(3));
        assertEquals(6, AdminChart.niceMax(5));
        assertEquals(10, AdminChart.niceMax(9));
        assertEquals(20, AdminChart.niceMax(11));
        assertEquals(40, AdminChart.niceMax(21));
        assertEquals(100, AdminChart.niceMax(100));
        assertEquals(200, AdminChart.niceMax(101));
        for (long peak = 0; peak < 5000; peak++) {
            long axis = AdminChart.niceMax(peak);
            assertTrue(axis >= peak && axis % 2 == 0, "peak " + peak);
        }
    }
}
