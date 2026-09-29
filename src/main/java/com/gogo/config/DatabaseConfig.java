package com.gogo.config;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Opens a JDBC connection using OS environment variables or a local .env file. */
public final class DatabaseConfig {
    private DatabaseConfig() {
    }

    public static Connection getConnection() throws SQLException {
        Map<String, String> localSettings = readLocalSettings();
        String url = requiredSetting("GOGO_DB_URL", localSettings);
        String user = requiredSetting("GOGO_DB_USER", localSettings);
        String password = requiredSetting("GOGO_DB_PASSWORD", localSettings);

        if (!url.startsWith("jdbc:mysql:")) {
            throw new IllegalStateException("GOGO_DB_URL must be a MySQL JDBC URL");
        }

        return DriverManager.getConnection(url, user, password);
    }

    private static String requiredSetting(String name, Map<String, String> localSettings) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            value = localSettings.get(name);
        }
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " is not configured in the environment or .env");
        }
        return value;
    }

    private static Map<String, String> readLocalSettings() {
        Path file = Path.of(System.getProperty("user.dir"), ".env");
        if (!Files.isRegularFile(file)) {
            return Map.of();
        }

        try {
            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            Map<String, String> settings = new HashMap<>();
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i).trim();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                int separator = line.indexOf('=');
                if (separator <= 0) {
                    throw new IllegalStateException("Invalid .env entry at line " + (i + 1));
                }
                String name = line.substring(0, separator).trim();
                String value = line.substring(separator + 1).trim();
                if (value.length() >= 2 &&
                    ((value.startsWith("\"") && value.endsWith("\"")) ||
                     (value.startsWith("'") && value.endsWith("'")))) {
                    value = value.substring(1, value.length() - 1);
                }
                settings.put(name, value);
            }
            return settings;
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to read local .env file", exception);
        }
    }
}
