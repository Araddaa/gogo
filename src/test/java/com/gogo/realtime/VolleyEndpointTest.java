package com.gogo.realtime;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class VolleyEndpointTest {
    @Test void sameSiteBrowsersAndNonBrowserClientsAreAllowed() {
        assertTrue(VolleyEndpoint.allowedOrigin("http://localhost:8080", "localhost:8080", null, ""));
        assertTrue(VolleyEndpoint.allowedOrigin("http://127.0.0.1:8080", "127.0.0.1:8080", null, ""));
        assertTrue(VolleyEndpoint.allowedOrigin("https://gogo.example.com", "gogo.example.com", null, ""), "기본 포트");
        assertTrue(VolleyEndpoint.allowedOrigin("http://192.168.0.5:8080", "192.168.0.5:8080", null, ""), "같은 와이파이에서 LAN 주소로 접속");
        assertTrue(VolleyEndpoint.allowedOrigin("https://gogo.example.com", "10.0.0.3:8080", "gogo.example.com", ""), "리버스 프록시 뒤");
        assertTrue(VolleyEndpoint.allowedOrigin(null, "localhost:8080", null, ""), "Origin이 없는 클라이언트(테스트·도구)");
        assertTrue(VolleyEndpoint.allowedOrigin("https://play.example.org", "localhost:8080", null, "https://play.example.org"), "허용 목록");
    }

    @Test void otherSitesCannotOpenRoomsThroughAVisitorsBrowser() {
        assertFalse(VolleyEndpoint.allowedOrigin("https://evil.example", "localhost:8080", null, ""));
        assertFalse(VolleyEndpoint.allowedOrigin("http://localhost:9999", "localhost:8080", null, ""), "포트가 다르면 다른 출처");
        assertFalse(VolleyEndpoint.allowedOrigin("https://localhost:8080", "localhost", null, ""), "기본 포트와 다름");
        assertFalse(VolleyEndpoint.allowedOrigin("null", "localhost:8080", null, ""), "샌드박스 iframe·파일");
        assertFalse(VolleyEndpoint.allowedOrigin("http://localhost.evil.example:8080", "localhost:8080", null, ""));
        assertFalse(VolleyEndpoint.allowedOrigin("ftp://localhost:8080", "localhost:8080", null, ""));
    }
}
