package com.gogo.config;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import java.io.ByteArrayInputStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

public class JsonTest {
    public static ServletInputStream input(byte[] bytes) {
        var source = new ByteArrayInputStream(bytes);
        return new ServletInputStream() {
            @Override public int read() { return source.read(); }
            @Override public boolean isFinished() { return source.available() == 0; }
            @Override public boolean isReady() { return true; }
            @Override public void setReadListener(ReadListener listener) { throw new UnsupportedOperationException(); }
        };
    }
    HttpServletRequest request(String type, byte[] bytes) {
        var stream = input(bytes);
        return (HttpServletRequest) Proxy.newProxyInstance(getClass().getClassLoader(), new Class[]{HttpServletRequest.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getContentType" -> type;
                    case "getInputStream" -> stream;
                    default -> null;
                });
    }
    HttpServletRequest request(String type, String text) { return request(type, text.getBytes(StandardCharsets.UTF_8)); }
    void rejected(String type, String text, int status) {
        assertEquals(status, assertThrows(ApiException.class, () -> Json.body(request(type, text))).status);
    }
    @ParameterizedTest @ValueSource(strings={"application/jsonp", "application/json-invalid", "text/json", "text/plain", ""})
    void rejectsMediaTypesThatOnlyShareTheJsonPrefix(String type) { rejected(type, "{}", 415); }
    @Test void acceptsJsonWithParametersAndCaseInsensitiveMediaType() throws Exception {
        assertEquals("한글", Json.body(request("Application/JSON; charset=UTF-8", "{\"text\":\"한글\"}")).get("text").getAsString());
        rejected(null, "{}", 415);
    }
    @ParameterizedTest @ValueSource(strings={"", "null", "[]", "true", "{} {}", "{unquoted:1}", "{'a':1}", "{/*comment*/\"a\":1}", "{\"a\":NaN}", "{\"a\":1,}"})
    void rejectsNonObjectsMalformedAndLenientJson(String body) { rejected("application/json", body, 400); }
    @Test void enforcesTheLimitInUtf8BytesAndAcceptsTheExactBoundary() throws Exception {
        String exact = "{\"x\":\"" + "a".repeat(32760) + "\"}";
        assertEquals(32768, exact.getBytes(StandardCharsets.UTF_8).length);
        assertEquals(32760, Json.body(request("application/json", exact)).get("x").getAsString().length());
        rejected("application/json", exact + " ", 413);
        rejected("application/json", "{\"x\":\"" + "가".repeat(12000) + "\"}", 413);
    }
    @Test void rejectsMalformedUtf8InsteadOfSilentlyReplacingUserInput() {
        byte[] malformed = {'{','"','x','"',':','"',(byte)0xC3,'(', '"','}'};
        assertEquals(400, assertThrows(ApiException.class, () -> Json.body(request("application/json", malformed))).status);
    }
}
