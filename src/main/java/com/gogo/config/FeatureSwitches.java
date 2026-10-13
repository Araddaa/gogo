package com.gogo.config;

import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 관리자 화면에서 켜고 끄는 기능 스위치. APP_SETTING 표에 저장되고 .env·환경변수보다 우선한다.
 * 설정은 요청마다 읽히므로 DB를 매번 조회하지 않게 메모리에 두고, 읽지 못하면 1분 뒤에 다시 시도한다.
 * 여기 적힌 키만 바꿀 수 있다: DB 주소·계정·API 키 같은 비밀값은 관리자 화면에서도 건드리지 않는다.
 */
public final class FeatureSwitches {
    public record Switch(String key, String label, String description, boolean defaultValue) {}
    public record Row(Switch sw, boolean on, String source) {}

    public static final List<Switch> ALL = List.of(
            new Switch("GOGO_SLM_ENABLED", "타로 AI 해설", "타로 결과를 로컬 AI가 풀어서 설명해요. 끄면 규칙 기반 해설만 보여요.", false),
            new Switch("GOGO_MASCOT_SLM_ENABLED", "감감이 AI 대화", "감감이가 AI 모델(이 PC 또는 Colab GPU)로 대답해요. 끄면 정해진 안내 문구로만 답해요.", false),
            new Switch("GOGO_MASCOT_WEB_SEARCH_ENABLED", "감감이 웹 검색", "감감이가 답할 때 웹 검색 결과를 참고해요.", false),
            new Switch("GOGO_FOOD_INFO_BACKFILL", "음식점 정보 자동 채우기", "3시간마다 관광공사 API로 음식점 메뉴를 하루 700곳까지 채워요.", true));

    static final String ADMIN = "관리자 설정", FILE = ".env", DEFAULT = "기본값";
    private static final long RETRY_MS = 60_000;
    private static volatile Map<String, String> cache;
    private static volatile long retryAt;

    private FeatureSwitches() {}

    public static Switch find(String key) {
        for (Switch sw : ALL) if (sw.key().equals(key)) return sw;
        return null;
    }

    /** Saved overrides; empty (not failing) while the database cannot be read. */
    public static Map<String, String> overrides() {
        Map<String, String> current = cache;
        if (current != null) return current;
        if (System.currentTimeMillis() < retryAt) return Map.of();
        synchronized (FeatureSwitches.class) {
            if (cache != null) return cache;
            if (System.currentTimeMillis() < retryAt) return Map.of();
            try { return cache = load(); }
            catch (SQLException | RuntimeException e) { retryAt = System.currentTimeMillis() + RETRY_MS; return Map.of(); }
        }
    }

    /** Re-reads the table, e.g. after another server or a manual SQL edit changed it. */
    public static void reload() throws SQLException {
        synchronized (FeatureSwitches.class) { cache = load(); retryAt = 0; }
    }

    /** value null removes the override, so the .env value (or the built-in default) applies again. */
    public static void set(String key, Boolean value, long adminId) throws SQLException {
        if (find(key) == null) throw new ApiException(400, "바꿀 수 없는 설정이에요.");
        Database.initialize();
        try (Connection c = Database.open()) {
            if (value == null) {
                try (var s = c.prepareStatement("DELETE FROM APP_SETTING WHERE SETTING_KEY=?")) { s.setString(1, key); s.executeUpdate(); }
            } else {
                try (var s = c.prepareStatement("INSERT INTO APP_SETTING(SETTING_KEY,SETTING_VALUE,UPDATED_BY,UPDATED_AT) VALUES(?,?,?,NOW()) "
                        + "ON DUPLICATE KEY UPDATE SETTING_VALUE=VALUES(SETTING_VALUE),UPDATED_BY=VALUES(UPDATED_BY),UPDATED_AT=NOW()")) {
                    s.setString(1, key); s.setString(2, value.toString()); s.setLong(3, adminId); s.executeUpdate();
                }
            }
        }
        reload();
    }

    private static Map<String, String> load() throws SQLException {
        var out = new HashMap<String, String>();
        try (Connection c = Database.open(); var s = c.prepareStatement("SELECT SETTING_KEY,SETTING_VALUE FROM APP_SETTING")) {
            s.setQueryTimeout(5);
            try (var r = s.executeQuery()) {
                while (r.next()) if (find(r.getString(1)) != null) out.put(r.getString(1), r.getString(2));
            }
        } catch (SQLException e) {
            if (e.getErrorCode() == 1146) return Map.of(); // Table not created yet: Database.initialize() adds it.
            throw e;
        }
        return Map.copyOf(out);
    }

    /** Effective state of every switch and where it comes from. */
    public static List<Row> view() {
        Map<String, String> base;
        try { base = Database.fileAndEnvironment(); } catch (IOException e) { base = Map.of(); }
        return view(base, overrides());
    }

    static List<Row> view(Map<String, String> base, Map<String, String> overrides) {
        var rows = new ArrayList<Row>();
        for (Switch sw : ALL) {
            String saved = overrides.get(sw.key()), file = base.getOrDefault(sw.key(), "").strip();
            if (saved != null) rows.add(new Row(sw, Boolean.parseBoolean(saved), ADMIN));
            else if (!file.isEmpty()) rows.add(new Row(sw, sw.defaultValue() ? !"false".equalsIgnoreCase(file) : Boolean.parseBoolean(file), FILE));
            else rows.add(new Row(sw, sw.defaultValue(), DEFAULT));
        }
        return rows;
    }
}
