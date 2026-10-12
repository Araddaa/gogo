package com.gogo.service;

import java.net.URI;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DevDashboardTest {
    @Test void secretsAreReportedOnlyAsSetOrEmpty() {
        var config = Map.of("GOGO_DB_PASSWORD", "hunter2-secret", "TOUR_API_KEY", "key-123", "GOGO_DB_URL", "jdbc:mysql://db.example:3306/x",
                "GOGO_SLM_ENABLED", "true", "GOGO_MASCOT_SLM_ENDPOINT", "http://127.0.0.1:8083/v1/mascot/chat");
        var settings = DevDashboard.settings(config);
        String all = settings.toString();
        assertFalse(all.contains("hunter2"));
        assertFalse(all.contains("key-123"));
        assertFalse(all.contains("db.example"));
        var values = settings.stream().collect(java.util.stream.Collectors.toMap(DevDashboard.Item::label, DevDashboard.Item::value));
        assertEquals("설정됨", values.get("GOGO_DB_PASSWORD"));
        assertEquals("비어 있음", values.get("GOGO_DB_USER"));
        assertEquals("true", values.get("GOGO_SLM_ENABLED"));
        assertEquals("(기본값)", values.get("GOGO_SLM_ENDPOINT"));
        assertEquals("http://127.0.0.1:8083/v1/mascot/chat", values.get("GOGO_MASCOT_SLM_ENDPOINT"));
    }

    @Test void onlyLocalEndpointsAreContacted() {
        assertEquals(URI.create("http://127.0.0.1:8083/health"), DevDashboard.healthUri("http://127.0.0.1:8083/v1/mascot/chat"));
        assertEquals(URI.create("http://localhost:8081/health"), DevDashboard.healthUri(" http://localhost:8081/v1/chat/completions "));
        for (String remote : new String[]{"http://10.0.0.5:8083/v1", "https://127.0.0.1:8083/", "http://user@127.0.0.1:8083/", "http://evil.example/"})
            assertThrows(IllegalArgumentException.class, () -> DevDashboard.healthUri(remote), remote);
        var off = DevDashboard.service("감감이", false, "http://10.0.0.5/");
        assertEquals("OFF", off.state());
        var refused = DevDashboard.service("감감이", true, "http://10.0.0.5:8083/v1");
        assertEquals("DOWN", refused.state());
        assertEquals(0, refused.millis());
    }

    @Test void healthBodiesShowOnlyKnownFields() {
        assertEquals(" · ok", DevDashboard.summary("{\"status\":\"ok\",\"model_path\":\"C:/secret/model.gguf\"}"));
        assertEquals(" · gamgam-v5 · llama.cpp", DevDashboard.summary("{\"modelVersion\":\"gamgam-v5\",\"chatBackend\":\"llama.cpp\"}"));
        assertEquals("", DevDashboard.summary("not json"));
    }

    @Test void countsAndTimestampsAreReadable() {
        var number = java.text.NumberFormat.getIntegerInstance(java.util.Locale.KOREA);
        assertEquals("31,343", DevDashboard.display(31343L, number));
        assertEquals("2026-10-10 19:01", DevDashboard.display(java.time.LocalDateTime.of(2026, 10, 10, 19, 1, 19), number));
        assertEquals("2026-10-10 19:01", DevDashboard.display(java.sql.Timestamp.valueOf("2026-10-10 19:01:19"), number));
        assertEquals("—", DevDashboard.display(null, number));
    }

    @Test void uptimeIsReadable() {
        assertEquals("5분", DevDashboard.duration(5 * 60_000));
        assertEquals("2시간 3분", DevDashboard.duration((2 * 3600 + 3 * 60) * 1000L));
        assertEquals("1일 0시간 1분", DevDashboard.duration((86400 + 60) * 1000L));
    }
}
