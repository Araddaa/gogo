package com.gogo.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SchemaCatalogTest {
    private static final Pattern CREATE = Pattern.compile("CREATE TABLE IF NOT EXISTS (\\w+) \\((.*?)\\n\\)\\s*ENGINE", Pattern.DOTALL);
    private static final Pattern FOREIGN = Pattern.compile("FOREIGN KEY \\((\\w+)\\)\\s*REFERENCES (\\w+)");
    private static final Pattern ADDED = Pattern.compile("ALTER TABLE (\\w+) ADD COLUMN (\\w+)");
    private static final Set<String> NOT_COLUMNS = Set.of("PRIMARY", "UNIQUE", "KEY", "INDEX", "CONSTRAINT", "FOREIGN", "CHECK", "ON");

    /** Tables, columns and foreign keys as the SQL files (plus columns Database.java adds at startup) define them. */
    private record Schema(Map<String, List<String>> columns, Set<String> foreignKeys) {}

    private static Schema sqlSchema() throws IOException {
        var files = new ArrayList<Path>();
        try (Stream<Path> runtime = Files.list(Path.of("src/main/resources/db")); Stream<Path> migrations = Files.list(Path.of("db/migrations"))) {
            Stream.concat(runtime, migrations).filter(p -> p.toString().endsWith(".sql")).sorted().forEach(files::add);
        }
        var columns = new LinkedHashMap<String, List<String>>();
        var foreignKeys = new TreeSet<String>();
        for (Path file : files) {
            String sql = Files.readString(file, StandardCharsets.UTF_8).replace("\r\n", "\n");
            var create = CREATE.matcher(sql);
            while (create.find()) {
                String table = create.group(1);
                var names = new ArrayList<String>();
                for (String line : create.group(2).split("\n")) {
                    String trimmed = line.strip();
                    if (trimmed.isEmpty() || trimmed.startsWith("--")) continue;
                    String first = trimmed.split("[\\s(]")[0];
                    if (!NOT_COLUMNS.contains(first) && first.matches("[A-Z_0-9]+")) names.add(first);
                }
                columns.put(table, names);
                var fk = FOREIGN.matcher(create.group(2));
                while (fk.find()) foreignKeys.add(table + "." + fk.group(1) + ">" + fk.group(2));
            }
        }
        var added = ADDED.matcher(Files.readString(Path.of("src/main/java/com/gogo/config/Database.java"), StandardCharsets.UTF_8));
        while (added.find()) {
            var list = columns.get(added.group(1));
            if (list != null && !list.contains(added.group(2))) list.add(added.group(2));
        }
        return new Schema(columns, foreignKeys);
    }

    @Test void catalogDescribesEveryTableAndColumnOfTheSqlFiles() throws IOException {
        var sql = sqlSchema();
        var catalog = SchemaCatalog.catalog();
        var described = new LinkedHashMap<String, List<String>>();
        for (var t : catalog.tables()) described.put(t.name(), t.columns().stream().map(SchemaCatalog.Column::name).toList());
        assertEquals(new TreeSet<>(sql.columns().keySet()), new TreeSet<>(described.keySet()), "same tables as the SQL files");
        sql.columns().forEach((table, names) -> assertEquals(new TreeSet<>(names), new TreeSet<>(described.get(table)), "columns of " + table));
    }

    @Test void foreignKeysMatchAndLogicalReferencesAreMarked() throws IOException {
        var sql = sqlSchema();
        var fromCatalog = new TreeSet<String>();
        for (var t : SchemaCatalog.catalog().tables()) for (var c : t.columns())
            if (c.references() != null && !c.logical()) fromCatalog.add(t.name() + "." + c.name() + ">" + c.references());
        assertEquals(sql.foreignKeys(), fromCatalog);
    }

    @Test void everyEntryIsCompleteAndPointsToKnownNames() {
        var catalog = SchemaCatalog.catalog();
        var domains = new HashSet<String>();
        catalog.domains().forEach(d -> domains.add(d.key()));
        var tables = new HashSet<String>();
        catalog.tables().forEach(t -> tables.add(t.name()));
        for (var t : catalog.tables()) {
            assertTrue(domains.contains(t.domain()), t.name() + " domain");
            assertFalse(t.summary().isBlank(), t.name() + " summary");
            assertFalse(t.label().isBlank(), t.name() + " label");
            assertTrue(Files.exists(Path.of(t.file())), t.name() + " file " + t.file());
            assertTrue(t.columns().stream().anyMatch(SchemaCatalog.Column::pk), t.name() + " has a primary key");
            for (var c : t.columns()) {
                assertFalse(c.description() == null || c.description().isBlank(), t.name() + "." + c.name() + " description");
                if (c.references() != null) assertTrue(tables.contains(c.references()), t.name() + "." + c.name() + " -> " + c.references());
            }
        }
    }

    @Test void comparisonFindsMissingAndUndocumentedTablesAndColumns() {
        var catalog = new SchemaCatalog.Catalog(1, List.of(new SchemaCatalog.Domain("d", "D", "")), List.of(
                table("A", "ID", "NAME"), table("B", "ID"), table("C", "ID")));
        var report = SchemaCatalog.compare(catalog,
                Map.of("a", new long[]{10, 2048}, "B", new long[]{5, 1024}, "LEGACY", new long[]{1, 1}),
                Map.of("a", List.of("id", "extra_col"), "B", List.of("ID")));
        assertTrue(report.tables().get("A").exists());
        assertEquals(List.of("NAME"), report.tables().get("A").missingColumns());
        assertEquals(List.of("EXTRA_COL"), report.tables().get("A").extraColumns());
        assertFalse(report.tables().get("C").exists());
        assertEquals(List.of("LEGACY"), report.extraTables());
        assertEquals(2, report.present());
        assertEquals(15, report.rows(), "rows of the catalog tables only");
        assertEquals(3072, report.bytes());
        assertEquals(4, report.differences(), "missing column, extra column, missing table, extra table");
    }

    @Test void sizesAndJsonAreSafeForThePage() {
        assertEquals("512 B", SchemaCatalog.size(512));
        assertEquals("1.5 KB", SchemaCatalog.size(1536));
        assertEquals("120 MB", SchemaCatalog.size(120L * 1024 * 1024));
        String json = SchemaCatalog.json(null);
        assertTrue(json.contains("\"APP_USER\""));
        assertFalse(json.contains("<"), "no raw < inside the inline script tag");
    }

    private static SchemaCatalog.Table table(String name, String... columns) {
        var list = new ArrayList<SchemaCatalog.Column>();
        for (int i = 0; i < columns.length; i++) list.add(new SchemaCatalog.Column(columns[i], "BIGINT", "x", i == 0, true, false, null, false, false));
        return new SchemaCatalog.Table(name, "d", name, "x", "x", List.of(), List.of(), List.of(), list);
    }
}
