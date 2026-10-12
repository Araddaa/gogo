package com.gogo.service;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class LodgingServiceTest {
    @Test void readsOneOrManyItemsAndEmptyResults() throws Exception {
        String one = "{\"response\":{\"header\":{\"resultCode\":\"0000\"},\"body\":{\"items\":{\"item\":{\"contentid\":\"1\",\"title\":\"바다 호텔\",\"mapx\":\"129.16\",\"mapy\":\"35.16\",\"dist\":\"420.6\"}}}}}";
        var found = LodgingService.parse(one);
        assertEquals(1, found.size());
        assertEquals("바다 호텔", found.get(0).name());
        assertEquals(421, found.get(0).distanceMeters());
        assertTrue(LodgingService.parse("{\"response\":{\"header\":{\"resultCode\":\"0000\"},\"body\":{\"items\":\"\"}}}").isEmpty());
        assertTrue(LodgingService.parse("{\"response\":{\"header\":{\"resultCode\":\"0000\"},\"body\":{}}}").isEmpty());
    }

    /** 예상과 다른 응답 모양이 와도 처리 안 된 예외(500)가 나면 안 된다. 빈 목록이거나 화면에 보여줄 수 있는 Unavailable이다. */
    @Test void unexpectedShapesBecomeUnavailableInsteadOfServerErrors() {
        String[] bodies = {
            "{\"resultCode\":\"22\",\"resultMsg\":\"LIMITED_NUMBER_OF_SERVICE_REQUESTS_EXCEEDS_ERROR\"}",
            "{\"response\":{\"header\":{\"resultCode\":null},\"body\":{}}}",
            "{\"response\":{\"header\":{\"resultCode\":\"0000\"},\"body\":\"\"}}",
            "{\"response\":\"\"}",
            "{\"response\":{\"header\":\"x\",\"body\":{\"items\":{\"item\":[1,\"a\",null]}}}}",
            "[]", "<OpenAPI_ServiceResponse/>", "{broken", null,
        };
        for (String body : bodies) {
            try { assertTrue(LodgingService.parse(body).isEmpty(), body); }
            catch (LodgingService.Unavailable expected) { /* 화면에 안내로 보여준다 */ }
            catch (RuntimeException e) { fail(body + " -> " + e); }
        }
        assertThrows(LodgingService.Unavailable.class, () -> LodgingService.parse("{\"resultCode\":\"22\"}"));
        assertThrows(LodgingService.Unavailable.class, () -> LodgingService.parse("<OpenAPI_ServiceResponse/>"));
    }

    @Test void gatewayErrorCodeIsShown() {
        var e = assertThrows(LodgingService.Unavailable.class, () -> LodgingService.parse("{\"resultCode\":\"22\"}"));
        assertTrue(e.getMessage().contains("(22)"), e.getMessage());
        var api = assertThrows(LodgingService.Unavailable.class, () -> LodgingService.parse("{\"response\":{\"header\":{\"resultCode\":\"30\"}}}"));
        assertTrue(api.getMessage().contains("(30)"), api.getMessage());
    }
}
