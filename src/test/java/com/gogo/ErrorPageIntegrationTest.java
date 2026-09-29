package com.gogo;

import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

/** Run against Jetty/Tomcat; these checks do not need or modify the database. */
@EnabledIfSystemProperty(named = "gogo.errors.integration", matches = "true")
class ErrorPageIntegrationTest {
    private final HttpClient client = HttpClient.newHttpClient();
    private final String base = System.getProperty("gogo.test.baseUrl", "http://localhost:8080/gogo");

    private HttpResponse<String> request(String path, String method) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(15))
                .method(method, HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
    }

    private void assertErrorPage(HttpResponse<String> response, int status) {
        assertEquals(status, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("text/html"));
        assertEquals("no-store", response.headers().firstValue("Cache-Control").orElse(""));
        assertTrue(response.body().contains("id=\"error-title\""));
        assertTrue(response.body().contains("ERROR " + status));
        assertTrue(response.body().contains("감감 안내소"));
        String context = URI.create(base).getPath();
        assertTrue(response.body().contains("href=\"" + context + "/#games\""));
        assertFalse(response.body().contains("HTTP ERROR"));
        assertFalse(response.body().contains("Exception:"));
        assertFalse(response.body().contains("at com.gogo"));
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 401, 403, 404, 405, 408, 409, 410, 413, 415, 418, 422, 429, 500, 502, 503, 504})
    void statusPagesRenderAndKeepTheirHttpStatus(int status) throws Exception {
        assertErrorPage(request("/errors/" + status, "GET"), status);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/missing-error-page-check", "/dart/missing-error-page-check", "/errors/invalid", "/WEB-INF/views/error.jsp"})
    void realMissingPagesUseTheBranded404(String path) throws Exception {
        assertErrorPage(request(path, "GET"), 404);
    }

    @Test void unsupportedPostUsesTheErrorDispatcherWithoutBecoming500() throws Exception {
        assertErrorPage(request("/home", "POST"), 405);
    }

    @Test void apiMissingResourceStaysJson() throws Exception {
        var response = request("/api/missing-error-page-check", "GET");
        assertEquals(404, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("application/json"));
        assertEquals("HTTP_404", JsonParser.parseString(response.body()).getAsJsonObject().get("code").getAsString());
    }

    @Test void existingApiCsrfResponseStaysJson() throws Exception {
        var response = request("/api/preferences", "POST");
        assertEquals(403, response.statusCode());
        assertTrue(JsonParser.parseString(response.body()).getAsJsonObject().has("message"));
    }

    @Test void headKeepsStatusWithoutABody() throws Exception {
        for (String path : new String[]{"/errors/500", "/missing-error-page-check"}) {
            var response = request(path, "HEAD");
            assertEquals(path.startsWith("/errors") ? 500 : 404, response.statusCode());
            assertTrue(response.body().isEmpty());
        }
    }

    @Test void stylesAreAvailableAndTheErrorPageDoesNotCreateASession() throws Exception {
        assertEquals(200, request("/assets/css/error.css", "GET").statusCode());
        assertEquals(200, request("/assets/css/app.css", "GET").statusCode());
        assertTrue(request("/errors/404", "GET").headers().allValues("Set-Cookie").isEmpty());
    }
}
