package com.gogo.controller;

import com.google.gson.JsonParser;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ErrorServletTest {
    @Test void postExceptionRenders500WithoutExposingServerDetailsOrReplayingThePost() throws Exception {
        var exchange = new Exchange("/holiday/dart/throw", null);
        exchange.attributes.put(RequestDispatcher.ERROR_EXCEPTION, new IllegalStateException("private database credential"));
        exchange.attributes.put(RequestDispatcher.ERROR_MESSAGE, "private database credential");
        exchange.render();
        assertEquals(500, exchange.status);
        assertEquals("/WEB-INF/views/error.jsp", exchange.view);
        assertEquals(500, exchange.attributes.get("errorStatus"));
        assertFalse(exchange.attributes.get("errorDescription").toString().contains("private"));
        assertEquals("no-store", exchange.headers.get("Cache-Control"));
        // The developer page lists it with the original path and the exception type, never the message.
        var logged = com.gogo.config.ServerErrorLog.recent().get(0);
        assertEquals("/holiday/dart/throw", logged.path());
        assertEquals("IllegalStateException", logged.type());
        assertFalse(logged.toString().contains("private"));
    }

    @Test void apiExceptionReturnsSafeJsonWithTheOriginalStatus() throws Exception {
        var exchange = new Exchange("/holiday/api/recommendations", 503);
        exchange.attributes.put(RequestDispatcher.ERROR_MESSAGE, "SQL connection secret");
        exchange.render();
        assertEquals(503, exchange.status);
        assertEquals("application/json;charset=UTF-8", exchange.contentType);
        assertNull(exchange.view);
        var json = JsonParser.parseString(exchange.body.toString()).getAsJsonObject();
        assertEquals("HTTP_503", json.get("code").getAsString());
        assertFalse(json.get("message").getAsString().contains("secret"));
    }

    @Test void apiPrefixMustBeACompletePathSegment() throws Exception {
        var exchange = new Exchange("/holiday/apiary", 404);
        exchange.render();
        assertEquals("text/html;charset=UTF-8", exchange.contentType);
        assertEquals(404, exchange.status);
        assertNotNull(exchange.view);
    }

    @Test void earlyContainerErrorKeepsStatusEvenWithoutServletErrorAttributes() throws Exception {
        var exchange = new Exchange(null, null);
        exchange.status = 404;
        exchange.render();
        assertEquals(404, exchange.status);
        assertEquals(404, exchange.attributes.get("errorStatus"));
    }

    /** Strict doubles fail if error handling unexpectedly touches sessions, a body, or other services. */
    private static final class Exchange {
        final Map<String, Object> attributes = new HashMap<>();
        final Map<String, String> headers = new HashMap<>();
        final StringWriter body = new StringWriter();
        int status;
        String view;
        String contentType;

        Exchange(String originalUri, Integer status) {
            attributes.put(RequestDispatcher.ERROR_REQUEST_URI, originalUri);
            if (status != null) attributes.put(RequestDispatcher.ERROR_STATUS_CODE, status);
        }

        void render() throws Exception {
            var request = (HttpServletRequest) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{HttpServletRequest.class}, (proxy, method, args) -> {
                return switch (method.getName()) {
                    case "getDispatcherType" -> DispatcherType.ERROR;
                    case "getMethod" -> "POST";
                    case "getContextPath" -> "/holiday";
                    case "getAttribute" -> attributes.get((String) args[0]);
                    case "setAttribute" -> { attributes.put((String) args[0], args[1]); yield null; }
                    case "getRequestDispatcher" -> {
                        view = (String) args[0];
                        yield Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{RequestDispatcher.class}, (dispatcher, action, values) -> {
                            if (!action.getName().equals("forward")) throw new AssertionError(action.getName());
                            return null;
                        });
                    }
                    default -> throw new AssertionError("Unexpected request operation: " + method.getName());
                };
            });
            var response = (HttpServletResponse) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{HttpServletResponse.class}, (proxy, method, args) -> {
                switch (method.getName()) {
                    case "setStatus" -> status = (Integer) args[0];
                    case "setContentType" -> contentType = (String) args[0];
                    case "setCharacterEncoding" -> assertEquals("UTF-8", args[0]);
                    case "setHeader" -> headers.put((String) args[0], (String) args[1]);
                    case "getWriter" -> { return new PrintWriter(body); }
                    case "getStatus" -> { return status; }
                    default -> throw new AssertionError("Unexpected response operation: " + method.getName());
                }
                return null;
            });
            new ErrorServlet().service(request, response);
        }
    }
}
