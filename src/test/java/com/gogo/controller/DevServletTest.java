package com.gogo.controller;

import jakarta.servlet.http.HttpServletRequest;
import java.lang.reflect.Proxy;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DevServletTest {
    private static HttpServletRequest request(String remote, Map<String, String> headers) {
        return (HttpServletRequest) Proxy.newProxyInstance(DevServletTest.class.getClassLoader(), new Class<?>[]{HttpServletRequest.class}, (proxy, method, args) ->
            switch (method.getName()) {
                case "getRemoteAddr" -> remote;
                case "getHeader" -> headers.get((String) args[0]);
                default -> throw new AssertionError("Unexpected request operation: " + method.getName());
            });
    }

    @Test void onlyDirectLoopbackRequestsOpenThePage() {
        for (String local : new String[]{"127.0.0.1", "127.0.0.5", "::1", "0:0:0:0:0:0:0:1", "[::1]"})
            assertTrue(DevServlet.allowed(request(local, Map.of()), Map.of()), local);
        for (String remote : new String[]{"192.168.0.5", "10.0.0.1", "203.0.113.7", "2001:db8::1", "localhost", "", "127.0.0.1.evil"})
            assertFalse(DevServlet.allowed(request(remote, Map.of()), Map.of()), remote);
        assertFalse(DevServlet.allowed(request(null, Map.of()), Map.of()));
    }

    @Test void aProxyOnTheSameMachineDoesNotCountAsLocal() {
        for (String header : new String[]{"X-Forwarded-For", "Forwarded", "X-Real-IP", "X-Forwarded-Host"})
            assertFalse(DevServlet.allowed(request("127.0.0.1", Map.of(header, "203.0.113.7")), Map.of()), header);
    }

    @Test void theSettingTurnsThePageOff() {
        assertFalse(DevServlet.allowed(request("127.0.0.1", Map.of()), Map.of("GOGO_DEV_DASHBOARD", "false")));
        assertFalse(DevServlet.allowed(request("127.0.0.1", Map.of()), Map.of("GOGO_DEV_DASHBOARD", " FALSE ")));
        assertTrue(DevServlet.allowed(request("127.0.0.1", Map.of()), Map.of("GOGO_DEV_DASHBOARD", "true")));
    }
}
