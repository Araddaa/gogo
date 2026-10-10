package com.gogo.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RouteServletTest {
    private static final RouteServlet SERVLET = new RouteServlet();

    /** One POST to /route with a session that already shows a route. */
    private static final class Post {
        final Map<String, Object> session = new HashMap<>(Map.of("csrfToken", "csrf", "routeSourceKey", "result:1", "routeSourceUrl", "/gogo/route"));
        final Map<String, String> params = new HashMap<>(Map.of("_csrf", "csrf", "sourceKey", "result:1"));
        String redirect;
        Integer error;

        Post with(String name, String value) { params.put(name, value); return this; }

        Post send() throws Exception {
            var httpSession = (HttpSession) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{HttpSession.class}, (proxy, method, args) ->
                switch (method.getName()) {
                    case "getAttribute" -> session.get((String) args[0]);
                    case "setAttribute" -> { session.put((String) args[0], args[1]); yield null; }
                    case "removeAttribute" -> { session.remove((String) args[0]); yield null; }
                    default -> throw new AssertionError("Unexpected session operation: " + method.getName());
                });
            var request = (HttpServletRequest) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{HttpServletRequest.class}, (proxy, method, args) ->
                switch (method.getName()) {
                    case "setCharacterEncoding" -> null;
                    case "getSession" -> httpSession;
                    case "getParameter" -> params.get((String) args[0]);
                    default -> throw new AssertionError("Unexpected request operation: " + method.getName());
                });
            var response = (HttpServletResponse) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{HttpServletResponse.class}, (proxy, method, args) -> {
                switch (method.getName()) {
                    case "sendRedirect" -> redirect = (String) args[0];
                    case "sendError" -> error = (Integer) args[0];
                    default -> throw new AssertionError("Unexpected response operation: " + method.getName());
                }
                return null;
            });
            SERVLET.doPost(request, response);
            return this;
        }

        Object notice() { return session.get(RouteServlet.NOTICE); }
    }

    private static Post origin() {
        return new Post().with("departureTime", "09:30").with("originName", "서울역").with("originLat", "37.5547").with("originLng", "126.9707");
    }

    @Test void formErrorsReturnToTheRouteWithTheirMessage() throws Exception {
        var stale = new Post().with("sourceKey", "result:old").send();
        assertEquals("/gogo/route", stale.redirect);
        assertEquals("동선이 바뀌었어요. 지금 동선에서 다시 시도해주세요.", stale.notice());

        var badCoordinate = origin().with("originLat", "abc").send();
        assertEquals("/gogo/route", badCoordinate.redirect);
        assertEquals("출발지를 지도에서 다시 골라주세요.", badCoordinate.notice());

        var missingCoordinate = origin();
        missingCoordinate.params.remove("originLng");
        assertEquals("출발지를 지도에서 다시 골라주세요.", missingCoordinate.send().notice());

        assertEquals("출발시간을 확인해주세요.", origin().with("departureTime", "25:00").send().notice());
        assertEquals("이동시간을 분 단위 숫자로 입력해주세요.", origin().with("intercityMinutes", "1.5").send().notice());
        // RouteOrigin.read keeps its own specific message for out-of-range values.
        assertEquals("출발지 좌표·이름과 18시 이전 출발시간을 확인해주세요.", origin().with("departureTime", "19:00").send().notice());

        var expiredEdit = new Post().with("action", "edit").with("placeIds", "1,2").send();
        assertEquals("/gogo/route", expiredEdit.redirect);
        assertEquals("동선이 만료됐어요. 새로고침한 뒤 다시 시도해주세요.", expiredEdit.notice());
    }

    @Test void validOriginIsSavedWithoutANotice() throws Exception {
        var saved = origin().send();
        assertEquals("/gogo/route", saved.redirect);
        assertNull(saved.notice());
        assertNotNull(saved.session.get("routeOrigin"));
    }

    @Test void withoutARouteToReturnToTheStatusPageIsUsed() throws Exception {
        var post = new Post().with("sourceKey", "result:old");
        post.session.remove("routeSourceUrl");
        assertEquals(409, post.send().error);
        assertNull(post.redirect);
    }

    @Test void csrfFailureStaysAForbiddenPage() throws Exception {
        var post = origin().with("_csrf", "forged").send();
        assertEquals(403, post.error);
        assertNull(post.notice());
    }
}
