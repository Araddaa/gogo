package com.gogo.config;

import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FeatureSwitchesTest {
    private static FeatureSwitches.Row row(Map<String, String> base, Map<String, String> overrides, String key) {
        return FeatureSwitches.view(base, overrides).stream().filter(r -> r.sw().key().equals(key)).findFirst().orElseThrow();
    }

    @Test void adminOverrideWinsOverEnvFile() {
        var r = row(Map.of("GOGO_SLM_ENABLED", "true"), Map.of("GOGO_SLM_ENABLED", "false"), "GOGO_SLM_ENABLED");
        assertFalse(r.on());
        assertEquals(FeatureSwitches.ADMIN, r.source());
    }

    @Test void envFileThenBuiltInDefault() {
        var file = row(Map.of("GOGO_MASCOT_SLM_ENABLED", " true "), Map.of(), "GOGO_MASCOT_SLM_ENABLED");
        assertTrue(file.on());
        assertEquals(FeatureSwitches.FILE, file.source());
        var none = row(Map.of(), Map.of(), "GOGO_MASCOT_SLM_ENABLED");
        assertFalse(none.on());
        assertEquals(FeatureSwitches.DEFAULT, none.source());
    }

    @Test void backfillIsOnUnlessExplicitlyFalseLikeTheScheduler() {
        assertTrue(row(Map.of(), Map.of(), "GOGO_FOOD_INFO_BACKFILL").on());
        assertTrue(row(Map.of("GOGO_FOOD_INFO_BACKFILL", "yes"), Map.of(), "GOGO_FOOD_INFO_BACKFILL").on());
        assertFalse(row(Map.of("GOGO_FOOD_INFO_BACKFILL", "FALSE"), Map.of(), "GOGO_FOOD_INFO_BACKFILL").on());
    }

    @Test void onlyListedSwitchesCanBeChanged() {
        assertNull(FeatureSwitches.find("GOGO_DB_URL"));
        assertNull(FeatureSwitches.find("TOUR_API_KEY"));
        var e = assertThrows(ApiException.class, () -> FeatureSwitches.set("GOGO_DB_PASSWORD", true, 1));
        assertEquals(400, e.status);
    }
}
