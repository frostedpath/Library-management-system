package com.lms.repository;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Objects;

/**
 * Manages the SQLite database connection and runs schema DDL on initialization.
 */
public class SqlDatabase {

    private final String jdbcUrl;
    private final Path dbFilePath;

    public SqlDatabase(Path dbFilePath) {
        this.dbFilePath = Objects.requireNonNull(dbFilePath, "Database file path cannot be null.");
        this.jdbcUrl = "jdbc:sqlite:" + dbFilePath.toAbsolutePath().toString().replace('\\', '/');
    }

    public SqlDatabase(String jdbcUrl) {
        this.jdbcUrl = Objects.requireNonNull(jdbcUrl, "JDBC URL cannot be null.");
        this.dbFilePath = null;
    }

    public synchronized void initialize() throws SQLException {
        if (dbFilePath != null && dbFilePath.getParent() != null) {
            try {
                Files.createDirectories(dbFilePath.getParent());
            } catch (IOException e) {
                throw new SQLException("Could not create database directory: " + dbFilePath.getParent(), e);
            }
        }

        try (Connection conn = getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute("PRAGMA foreign_keys = ON;");
            String schemaSql = loadSchemaSql();
            for (String statement : schemaSql.split(";")) {
                String trimmed = statement.trim();
                if (!trimmed.isEmpty()) {
                    stmt.execute(trimmed);
                }
            }
        }
    }

    public Connection getConnection() throws SQLException {
        Connection conn = DriverManager.getConnection(jdbcUrl);
        try (Statement stmt = conn.createStatement()) {
            stmt.execute("PRAGMA foreign_keys = ON;");
        }
        return conn;
    }

    public String getJdbcUrl() {
        return jdbcUrl;
    }

    public Path getDbFilePath() {
        return dbFilePath;
    }

    private static String loadSchemaSql() throws SQLException {
        try (InputStream is = SqlDatabase.class.getResourceAsStream("/schema.sql")) {
            if (is == null) {
                throw new SQLException("Schema file '/schema.sql' not found in classpath resources.");
            }
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    String trimmed = line.trim();
                    if (!trimmed.startsWith("--")) {
                        sb.append(line).append('\n');
                    }
                }
                return sb.toString();
            }
        } catch (IOException e) {
            throw new SQLException("Error reading schema.sql: " + e.getMessage(), e);
        }
    }
}
