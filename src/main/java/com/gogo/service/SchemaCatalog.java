package com.gogo.service;

import com.gogo.config.Database;
import com.google.gson.Gson;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.*;

/**
 * 관리자 콘솔 "DB 구조" 화면의 데이터. 테이블·컬럼 설명은 db/schema-catalog.json에 사람이 적어 두고,
 * 실제 DB는 information_schema를 읽기만 해서 행 수·용량과 카탈로그와 다른 곳을 찾는다.
 */
public final class SchemaCatalog {
    public record Domain(String key, String name, String description) {}
    public record Column(String name, String type, String description, boolean pk, boolean notNull, boolean unique,
                         String references, boolean oneToOne, boolean logical) {}
    public record Table(String name, String domain, String label, String file, String summary, List<String> features,
                        List<String> code, List<String> notes, List<Column> columns) {
        public Table {
            features = features == null ? List.of() : List.copyOf(features);
            code = code == null ? List.of() : List.copyOf(code);
            notes = notes == null ? List.of() : List.copyOf(notes);
            columns = columns == null ? List.of() : List.copyOf(columns);
        }
    }
    public record Catalog(int version, List<Domain> domains, List<Table> tables) {
        public Catalog {
            domains = domains == null ? List.of() : List.copyOf(domains);
            tables = tables == null ? List.of() : List.copyOf(tables);
        }
    }
    /** What the database has for one catalog table. TABLE_ROWS is InnoDB's estimate, not an exact count. */
    public record Live(boolean exists, long rows, long bytes, List<String> missingColumns, List<String> extraColumns) {}
    public record Report(Map<String, Live> tables, List<String> extraTables, int present, long rows, long bytes, int differences) {}

    private static final Gson GSON = new Gson();
    private static volatile Catalog catalog;

    private SchemaCatalog() {}

    public static Catalog catalog() {
        Catalog loaded = catalog;
        if (loaded == null) {
            try (var in = SchemaCatalog.class.getResourceAsStream("/db/schema-catalog.json")) {
                if (in == null) throw new IllegalStateException("db/schema-catalog.json is missing from the classpath");
                loaded = GSON.fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), Catalog.class);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            catalog = loaded;
        }
        return loaded;
    }

    /** Reads the current schema's tables and columns (read-only) and compares them with the catalog. */
    public static Report inspect() throws SQLException {
        try (Connection c = Database.open()) {
            var tables = new HashMap<String, long[]>();
            try (var s = c.prepareStatement("SELECT TABLE_NAME, COALESCE(TABLE_ROWS, 0), COALESCE(DATA_LENGTH, 0) + COALESCE(INDEX_LENGTH, 0) "
                    + "FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_TYPE = 'BASE TABLE'"); var r = s.executeQuery()) {
                while (r.next()) tables.put(r.getString(1), new long[]{r.getLong(2), r.getLong(3)});
            }
            var columns = new HashMap<String, List<String>>();
            try (var s = c.prepareStatement("SELECT TABLE_NAME, COLUMN_NAME FROM information_schema.COLUMNS "
                    + "WHERE TABLE_SCHEMA = DATABASE() ORDER BY TABLE_NAME, ORDINAL_POSITION"); var r = s.executeQuery()) {
                while (r.next()) columns.computeIfAbsent(r.getString(1), k -> new ArrayList<>()).add(r.getString(2));
            }
            return compare(catalog(), tables, columns);
        }
    }

    /**
     * Pure comparison, so it can be tested without a database. Names are matched case-insensitively because
     * MySQL on Windows (lower_case_table_names=1) reports table names in lower case.
     */
    static Report compare(Catalog catalog, Map<String, long[]> dbTables, Map<String, List<String>> dbColumns) {
        var tables = upper(dbTables);
        var columns = upper(dbColumns);
        var live = new LinkedHashMap<String, Live>();
        int present = 0, differences = 0;
        long rows = 0, bytes = 0;
        for (Table t : catalog.tables()) {
            String key = t.name().toUpperCase(Locale.ROOT);
            long[] stats = tables.get(key);
            if (stats == null) {
                live.put(t.name(), new Live(false, 0, 0, List.of(), List.of()));
                differences++;
                continue;
            }
            present++;
            rows += stats[0];
            bytes += stats[1];
            var actual = new LinkedHashSet<String>();
            for (String name : columns.getOrDefault(key, List.of())) actual.add(name.toUpperCase(Locale.ROOT));
            var expected = new LinkedHashSet<String>();
            for (Column col : t.columns()) expected.add(col.name().toUpperCase(Locale.ROOT));
            var missing = new ArrayList<>(expected); missing.removeAll(actual);
            var extra = new ArrayList<>(actual); extra.removeAll(expected);
            differences += missing.size() + extra.size();
            live.put(t.name(), new Live(true, stats[0], stats[1], List.copyOf(missing), List.copyOf(extra)));
        }
        var known = new HashSet<String>();
        for (Table t : catalog.tables()) known.add(t.name().toUpperCase(Locale.ROOT));
        var extraTables = new ArrayList<String>();
        for (String name : tables.keySet()) if (!known.contains(name)) extraTables.add(name);
        Collections.sort(extraTables);
        differences += extraTables.size();
        return new Report(live, List.copyOf(extraTables), present, rows, bytes, differences);
    }

    private static <V> Map<String, V> upper(Map<String, V> map) {
        var out = new HashMap<String, V>();
        map.forEach((k, v) -> out.put(k.toUpperCase(Locale.ROOT), v));
        return out;
    }

    /** Catalog plus live report as JSON for the page script. Gson escapes &lt; &gt; &amp; so it is safe inside a script tag. */
    public static String json(Report report) {
        var data = new LinkedHashMap<String, Object>();
        data.put("catalog", catalog());
        data.put("live", report);
        return GSON.toJson(data);
    }

    /** "1.2 MB" style size for the page. */
    public static String size(long bytes) {
        if (bytes < 1024) return bytes + " B";
        String[] units = {"KB", "MB", "GB", "TB"};
        double value = bytes;
        int unit = -1;
        do { value /= 1024; unit++; } while (value >= 1024 && unit < units.length - 1);
        return String.format(Locale.ROOT, value >= 100 ? "%.0f %s" : "%.1f %s", value, units[unit]);
    }
}
