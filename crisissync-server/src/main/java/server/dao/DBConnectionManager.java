package server.dao;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

/**
 * Centralized MySQL configuration and connection manager (Server module only).
 * Matches DBConnectionManager in class_diagram_ecb.puml.
 */
public final class DBConnectionManager {

    private static final String DEFAULT_URL =
            "jdbc:mysql://localhost:3306/crisissync_proto?serverTimezone=Asia/Jerusalem&useSSL=false&allowPublicKeyRetrieval=true";
    private static final String DEFAULT_USER = "root";
    private static final String DEFAULT_PASSWORD = "326564846";
    private static final Path EXTERNAL_PROPERTIES_PATH = Path.of("db.properties");

    private DBConnectionManager() {
        // Utility class; prevent instantiation
    }

    public static String getUrl() {
        String sysProp = System.getProperty("db.url");
        if (sysProp != null && !sysProp.isBlank()) {
            return sysProp.trim();
        }
        String envVal = System.getenv("DB_URL");
        if (envVal != null && !envVal.isBlank()) {
            return envVal.trim();
        }
        String fileVal = loadExternalProperty("db.url");
        if (fileVal != null && !fileVal.isBlank()) {
            return fileVal.trim();
        }
        return DEFAULT_URL;
    }

    public static String getUser() {
        String sysProp = System.getProperty("db.user");
        if (sysProp != null && !sysProp.isBlank()) {
            return sysProp.trim();
        }
        String envVal = System.getenv("DB_USER");
        if (envVal != null && !envVal.isBlank()) {
            return envVal.trim();
        }
        String fileVal = loadExternalProperty("db.user");
        if (fileVal != null && !fileVal.isBlank()) {
            return fileVal.trim();
        }
        return DEFAULT_USER;
    }

    public static String getPassword() {
        String sysProp = System.getProperty("db.password");
        if (sysProp != null) {
            return sysProp;
        }
        String envVal = System.getenv("DB_PASSWORD");
        if (envVal != null) {
            return envVal;
        }
        String fileVal = loadExternalProperty("db.password");
        if (fileVal != null) {
            return fileVal;
        }
        return DEFAULT_PASSWORD;
    }

    private static String loadExternalProperty(String key) {
        if (!Files.isRegularFile(EXTERNAL_PROPERTIES_PATH)) {
            return null;
        }
        Properties props = new Properties();
        try (Reader reader = Files.newBufferedReader(EXTERNAL_PROPERTIES_PATH, StandardCharsets.UTF_8)) {
            props.load(reader);
            return props.getProperty(key);
        } catch (IOException ignored) {
            return null;
        }
    }

    public static void verifyConnection() throws SQLException {
        try (Connection conn = getConnection()) {
            if (!conn.isValid(3)) {
                throw new SQLException("Database connection validation failed.");
            }
        }
    }

    public static Connection getConnection() throws SQLException {
        return DriverManager.getConnection(getUrl(), getUser(), getPassword());
    }

    public static void beginTransaction(Connection conn) throws SQLException {
        if (conn != null && conn.getAutoCommit()) {
            conn.setAutoCommit(false);
        }
    }

    public static void commit(Connection conn) throws SQLException {
        if (conn != null) {
            try {
                conn.commit();
            } finally {
                conn.setAutoCommit(true);
            }
        }
    }

    public static void rollback(Connection conn) throws SQLException {
        if (conn != null) {
            try {
                conn.rollback();
            } finally {
                conn.setAutoCommit(true);
            }
        }
    }

    /**
     * Safely rolls back a transaction inside catch blocks without masking the original exception.
     */
    public static void rollbackQuietly(Connection conn) {
        if (conn != null) {
            try {
                rollback(conn);
            } catch (SQLException ignored) {
                // Ignore secondary rollback errors so the primary exception is preserved
            }
        }
    }
}