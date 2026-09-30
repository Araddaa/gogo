package com.gogo.controller;

import com.gogo.model.TarotArtStyle;
import com.gogo.model.TarotReading;
import com.gogo.service.TarotGame;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Proxy;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TarotStyleTest {
    @Test void firstVisitUsesClassicAndOffersBothStyles() throws Exception {
        var exchange = new Exchange();
        exchange.get();
        assertSame(TarotArtStyle.CLASSIC, exchange.attributes.get("artStyle"));
        assertArrayEquals(TarotArtStyle.values(), (TarotArtStyle[]) exchange.attributes.get("artStyles"));
        assertEquals("/WEB-INF/views/tarot.jsp", exchange.view);
        assertEquals("no-store", exchange.headers.get("Cache-Control"));
    }

    @Test void switchingAtEveryStageKeepsTheExactReadingAndOnlyChangesArt() throws Exception {
        for (TarotReading.Stage stage : TarotReading.Stage.values()) {
            var exchange = new Exchange();
            TarotReading reading = at(stage);
            exchange.session.put(TarotReading.SESSION_KEY, reading);
            String before = snapshot(reading);
            for (String style : List.of("cute", "classic", "cute")) {
                exchange.post("/style", style, true, "test-token");
                assertEquals(200, exchange.status);
                assertSame(reading, exchange.session.get(TarotReading.SESSION_KEY));
                assertEquals(before, snapshot(reading), stage + ": " + style);
                assertEquals(style, ((TarotArtStyle) exchange.attributes.get("artStyle")).getId());
                assertEquals(true, exchange.attributes.get("styleChanged"));
                assertEquals("/WEB-INF/views/tarot-table.jsp", exchange.view);
            }
        }
    }

    @Test void regularFormRedirectsBackToChooserAndChoiceSurvivesANewReading() throws Exception {
        var exchange = new Exchange();
        TarotReading original = at(TarotReading.Stage.READ);
        exchange.session.put(TarotReading.SESSION_KEY, original);
        exchange.post("/style", "cute", false, "test-token");
        assertEquals("/gogo/tarot#tr-art-style", exchange.headers.get("Location"));
        assertSame(original, exchange.session.get(TarotReading.SESSION_KEY));

        exchange.get();
        assertSame(TarotArtStyle.CUTE, exchange.attributes.get("artStyle"));
        assertEquals(true, exchange.attributes.get("styleChanged"));
        assertTrue(exchange.attributes.get("flash").toString().contains("귀여운"));
        exchange.get();
        assertEquals(false, exchange.attributes.get("styleChanged"));

        exchange.post("/new", null, true, "test-token");
        assertNotSame(original, exchange.session.get(TarotReading.SESSION_KEY));
        assertSame(TarotArtStyle.CUTE, exchange.attributes.get("artStyle"));
        assertEquals(TarotReading.Stage.SHUFFLE, ((TarotReading) exchange.attributes.get("reading")).getStage());
        var anotherSession = new Exchange();
        anotherSession.get();
        assertSame(TarotArtStyle.CLASSIC, anotherSession.attributes.get("artStyle"));
    }

    @Test void rejectsUnlistedStyleValuesWithoutChangingState() throws Exception {
        var exchange = new Exchange();
        TarotReading reading = at(TarotReading.Stage.REVEAL);
        exchange.session.put(TarotReading.SESSION_KEY, reading);
        exchange.session.put(TarotArtStyle.SESSION_KEY, TarotArtStyle.CUTE);
        String before = snapshot(reading);
        for (String invalid : Arrays.asList(null, "", "CUTE", "../classic", "classic/../../secret", "https://example.invalid/card")) {
            exchange.post("/style", invalid, true, "test-token");
            assertEquals(409, exchange.status);
            assertNull(exchange.view);
            assertSame(TarotArtStyle.CUTE, exchange.session.get(TarotArtStyle.SESSION_KEY));
            assertEquals(before, snapshot(reading));
        }
    }

    @Test void styleChangeRequiresCsrfAndDoesNotAcceptStylesFromGet() throws Exception {
        var exchange = new Exchange();
        for (String invalidToken : Arrays.asList(null, "", "wrong-token")) {
            exchange.post("/style", "cute", true, invalidToken);
            assertEquals(403, exchange.status);
            assertFalse(exchange.session.containsKey(TarotArtStyle.SESSION_KEY));
            assertFalse(exchange.session.containsKey(TarotReading.SESSION_KEY));
        }
        exchange.parameters.put("style", "cute");
        exchange.get();
        assertSame(TarotArtStyle.CLASSIC, exchange.attributes.get("artStyle"));
    }

    private static TarotReading at(TarotReading.Stage stage) {
        Random random = new Random(23);
        TarotReading reading = TarotGame.newReading(random);
        if (stage == TarotReading.Stage.SHUFFLE) return reading;
        for (int i = 0; i < 4; i++) TarotGame.shuffle(reading, random);
        TarotGame.split(reading, random);
        if (stage == TarotReading.Stage.CUTTING) return reading;
        TarotGame.cut(reading, 1);
        TarotGame.draw(reading, 0);
        if (stage == TarotReading.Stage.SPREAD) return reading;
        TarotGame.draw(reading, 30);
        TarotGame.draw(reading, 77);
        TarotGame.flip(reading, 0);
        if (stage == TarotReading.Stage.REVEAL) return reading;
        TarotGame.flip(reading, 1);
        TarotGame.flip(reading, 2);
        return reading;
    }

    private static String snapshot(TarotReading reading) {
        return List.of(reading.getId(), reading.getStage(), reading.getShuffles(), reading.isReversals(),
                Arrays.toString(reading.order()), Arrays.toString(reading.turned()), reading.getTaken(),
                reading.getPiles(), reading.getDrawnCount(), reading.getRevealedCount(), reading.getFresh(),
                reading.getSlots().stream().map(slot -> slot.getNumber() + ":" + slot.isFilled() + ":" + slot.isRevealed()
                        + ":" + slot.isReversed() + ":" + (slot.getCard() == null ? "hidden" : slot.getCard().getId())
                        + ":" + slot.getKeyword() + ":" + slot.getTravel()).toList()).toString();
    }

    /** Real controller with strict servlet doubles; no server or database is needed. */
    private static final class Exchange {
        final Map<String, Object> session = new HashMap<>(Map.of("csrfToken", "test-token"));
        final Map<String, Object> attributes = new HashMap<>();
        final Map<String, String> parameters = new HashMap<>(), headers = new HashMap<>();
        final TarotServlet servlet = new TarotServlet();
        String path, view;
        boolean fetch;
        int status;

        void get() throws Exception { path = null; reset(); servlet.doGet(request(), response()); }
        void post(String action, String style, boolean isFetch, String token) throws Exception {
            path = action; fetch = isFetch;
            parameters.clear(); parameters.put("style", style); parameters.put("_csrf", token);
            reset(); servlet.doPost(request(), response());
        }
        void reset() { attributes.clear(); headers.clear(); status = 200; view = null; }

        HttpServletRequest request() {
            HttpSession sessionProxy = (HttpSession) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{HttpSession.class}, (proxy, method, args) -> switch (method.getName()) {
                case "getAttribute" -> session.get((String) args[0]);
                case "setAttribute" -> { session.put((String) args[0], args[1]); yield null; }
                case "removeAttribute" -> { session.remove((String) args[0]); yield null; }
                default -> throw new AssertionError("Unexpected session operation: " + method.getName());
            });
            return (HttpServletRequest) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{HttpServletRequest.class}, (proxy, method, args) -> switch (method.getName()) {
                case "getSession" -> sessionProxy;
                case "setCharacterEncoding" -> { assertEquals("UTF-8", args[0]); yield null; }
                case "getPathInfo" -> path;
                case "getParameter" -> parameters.get((String) args[0]);
                case "getHeader" -> fetch && "X-Requested-With".equals(args[0]) ? "fetch" : null;
                case "getContextPath" -> "/gogo";
                case "setAttribute" -> { attributes.put((String) args[0], args[1]); yield null; }
                case "getRequestDispatcher" -> {
                    view = (String) args[0];
                    yield Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{RequestDispatcher.class}, (dispatcher, action, values) -> {
                        if (!action.getName().equals("forward")) throw new AssertionError(action.getName());
                        return null;
                    });
                }
                default -> throw new AssertionError("Unexpected request operation: " + method.getName());
            });
        }

        HttpServletResponse response() {
            return (HttpServletResponse) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{HttpServletResponse.class}, (proxy, method, args) -> {
                switch (method.getName()) {
                    case "setStatus", "sendError" -> status = (Integer) args[0];
                    case "setHeader" -> headers.put((String) args[0], (String) args[1]);
                    case "sendRedirect" -> { status = 302; headers.put("Location", (String) args[0]); }
                    case "setContentType" -> { }
                    case "getWriter" -> { return new PrintWriter(new StringWriter()); }
                    default -> throw new AssertionError("Unexpected response operation: " + method.getName());
                }
                return null;
            });
        }
    }
}
