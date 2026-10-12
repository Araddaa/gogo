package com.gogo.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;
import java.util.HashMap;
import java.util.Map;

public final class Database {
    private static volatile boolean initialized;

    /** \uC11C\uBC84 \uC124\uC815. \uAD00\uB9AC\uC790 \uD654\uBA74\uC5D0\uC11C \uBC14\uAFBC \uAE30\uB2A5 \uC2A4\uC704\uCE58\uAC00 .env\u00B7\uD658\uACBD\uBCC0\uC218\uBCF4\uB2E4 \uC6B0\uC120\uD55C\uB2E4. */
    public static Map<String, String> settings() throws IOException {
        Map<String, String> config = fileAndEnvironment();
        config.putAll(FeatureSwitches.overrides());
        return config;
    }

    /** .env(\uB610\uB294 GOGO_ENV_FILE)\uC640 \uD658\uACBD\uBCC0\uC218\uB97C \uD569\uCE5C \uC124\uC815. \uAC19\uC740 \uC774\uB984\uC774\uBA74 \uD658\uACBD\uBCC0\uC218\uAC00 \uC6B0\uC120\uD55C\uB2E4. */
    static Map<String, String> fileAndEnvironment() throws IOException {
        Map<String, String> config = new HashMap<>();
        String file = System.getenv().getOrDefault("GOGO_ENV_FILE", ".env");
        if (Files.exists(Path.of(file))) {
            for (String line : Files.readAllLines(Path.of(file), StandardCharsets.UTF_8)) {
                line = line.strip().replace("\uFEFF", "");
                if (line.isEmpty() || line.startsWith("#")) continue;
                int equals = line.indexOf('=');
                if (equals < 1) continue;
                String value = line.substring(equals + 1).strip();
                if (value.length() >= 2 && ((value.startsWith("\"") && value.endsWith("\"")) || (value.startsWith("'") && value.endsWith("'")))) value = value.substring(1, value.length() - 1);
                config.put(line.substring(0, equals).strip(), value);
            }
        }
        config.putAll(System.getenv());
        return config;
    }

    public static Connection open() throws SQLException {
        Map<String, String> config;
        // Switch overrides are loaded through this connection, so they must not be needed to open it.
        try { config = fileAndEnvironment(); } catch (IOException e) { throw new SQLException("Database configuration cannot be read", e); }
        String url = config.get("GOGO_DB_URL");
        if (url == null || !url.startsWith("jdbc:mysql://")) throw new SQLException("GOGO_DB_URL is not configured");
        try { Class.forName("com.mysql.cj.jdbc.Driver"); } catch (ClassNotFoundException e) { throw new SQLException(e); }
        var properties = new java.util.Properties();
        properties.setProperty("user", config.getOrDefault("GOGO_DB_USER", ""));
        properties.setProperty("password", config.getOrDefault("GOGO_DB_PASSWORD", ""));
        properties.setProperty("connectTimeout", "5000");
        properties.setProperty("socketTimeout", "15000");
        // 원격 DB에 수만 건을 적재할 때 addBatch를 여러 행 INSERT 한 번으로 묶어 보낸다 (일반 쿼리에는 영향 없음).
        properties.setProperty("rewriteBatchedStatements", "true");
        // 원격 DB에서는 받는 양이 곧 대기 시간이다. 장소 목록(약 3만 곳)을 압축 없이 받으면 10초 넘게, 압축하면 1초 남짓 걸린다.
        properties.setProperty("useCompression", "true");
        return DriverManager.getConnection(url, properties);
    }

    /** Additive initialization only: never execute the destructive draft db/schema.sql. */
    public static synchronized void initialize() throws SQLException {
        if (initialized) return;
        try (Connection c = open(); var input = Database.class.getResourceAsStream("/db/init.sql")) {
            if (input == null) throw new SQLException("Missing migration");
            String sql = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            for (String statement : sql.split(";")) {
                if (!statement.isBlank()) try (Statement s = c.createStatement()) { s.execute(statement); }
            }
            try(var reviews=Database.class.getResourceAsStream("/db/reviews.sql")){
                if(reviews==null)throw new SQLException("Missing review migration");
                for(String statement:new String(reviews.readAllBytes(),StandardCharsets.UTF_8).split(";")){
                    if(!statement.isBlank())try(Statement s=c.createStatement()){s.execute(statement);}
                }
            }
            // 나의 여행 지도: 직접 찍은 '다녀왔어요' 시·군·구
            try(var visits=Database.class.getResourceAsStream("/db/visits.sql")){
                if(visits==null)throw new SQLException("Missing visit migration");
                for(String statement:new String(visits.readAllBytes(),StandardCharsets.UTF_8).split(";")){
                    if(!statement.isBlank())try(Statement s=c.createStatement()){s.execute(statement);}
                }
            }
            try (ResultSet columns = c.getMetaData().getColumns(c.getCatalog(), null, "SAVED_RECOMMENDATION", "VISIT_STATUS")) {
                if (!columns.next()) try (Statement s = c.createStatement()) {
                    s.execute("ALTER TABLE SAVED_RECOMMENDATION ADD COLUMN VISIT_STATUS VARCHAR(10) NOT NULL DEFAULT 'WISH'");
                }
            }
            try (ResultSet columns = c.getMetaData().getColumns(c.getCatalog(), null, "APP_USER", "IS_ACTIVE")) {
                if (!columns.next()) try (Statement s = c.createStatement()) {
                    s.execute("ALTER TABLE APP_USER ADD COLUMN IS_ACTIVE TINYINT(1) NOT NULL DEFAULT 1");
                }
            }
            try (ResultSet columns = c.getMetaData().getColumns(c.getCatalog(), null, "APP_USER", "DEACTIVATED_AT")) {
                if (!columns.next()) try (Statement s = c.createStatement()) {
                    s.execute("ALTER TABLE APP_USER ADD COLUMN DEACTIVATED_AT DATETIME NULL");
                }
            }
            allowSlotSaves(c);
            try (var shared = Database.class.getResourceAsStream("/db/shared-trips.sql")) {
                if (shared == null) throw new SQLException("Missing shared trip migration");
                for (String statement : new String(shared.readAllBytes(), StandardCharsets.UTF_8).split(";"))
                    if (!statement.isBlank()) try (Statement s = c.createStatement()) { s.execute(statement); }
            }
            initialized = true;
        } catch (IOException e) { throw new SQLException("Cannot load migrations", e); }
    }
    /** 기존 보관함 규칙은 다트·룰렛·성향·타로만 허용해서 슬롯 보관이 거절됐다. */
    private static void allowSlotSaves(Connection c) throws SQLException {
        String name = null;
        boolean allowsSlot = false;
        try (var s = c.createStatement(); var r = s.executeQuery("""
                SELECT cc.CONSTRAINT_NAME, cc.CHECK_CLAUSE
                FROM information_schema.CHECK_CONSTRAINTS cc
                JOIN information_schema.TABLE_CONSTRAINTS tc
                  ON tc.CONSTRAINT_SCHEMA = cc.CONSTRAINT_SCHEMA AND tc.CONSTRAINT_NAME = cc.CONSTRAINT_NAME
                WHERE tc.TABLE_SCHEMA = DATABASE() AND tc.TABLE_NAME = 'SAVED_RECOMMENDATION'
                  AND cc.CHECK_CLAUSE LIKE '%GAME_TYPE%'
                """)) {
            if (r.next()) {
                name = r.getString(1);
                String clause = r.getString(2);
                allowsSlot = clause != null && clause.contains("SLOT");
            }
        }
        if (name == null || allowsSlot) return;
        if (!name.matches("[A-Za-z0-9_]+")) return;
        try (Statement s = c.createStatement()) {
            s.execute("ALTER TABLE SAVED_RECOMMENDATION DROP CHECK " + name);
            s.execute("ALTER TABLE SAVED_RECOMMENDATION ADD CONSTRAINT CHK_SAVED_GAME_TYPE CHECK (GAME_TYPE IN ('DART', 'ROULETTE', 'MBTI', 'TAROT', 'SLOT'))");
        }
    }

    private Database() { }
}
