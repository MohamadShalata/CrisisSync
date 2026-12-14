package server.dao;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

/**
 * Centralized MySQL configuration and connection manager (Server module only).
 * Matches DBConnectionManager in class_diagram_ecb.puml.
 */
public final class DBConnectionManager {

    private static final String DEFAULT_URL =
            "jdbc:mysql://localhost:3306/crisissync_proto?serverTimezone=Asia/Jerusalem&useSSL=false&allowPublicKeyRetrieval=true";
    private static final String DEFAULT_USER = "root";
    private static final String DEFAULT_PASSWORD = "326564846";

    private static volatile String configuredUrl;
    private static volatile String configuredUser;
    private static volatile String configuredPassword;

    private DBConnectionManager() {
        // Utility class; prevent instantiation
    }

    public static void configure(String url, String user, String password) {
        configuredUrl = (url != null && !url.isBlank()) ? url.trim() : null;
        configuredUser = (user != null && !user.isBlank()) ? user.trim() : null;
        configuredPassword = (password != null) ? password : null;
    }

    public static String getUrl() {
        if (configuredUrl != null) {
            return configuredUrl;
        }
        return System.getProperty("db.url",
                System.getenv().getOrDefault("DB_URL", DEFAULT_URL));
    }

    public static String getUser() {
        if (configuredUser != null) {
            return configuredUser;
        }
        return System.getProperty("db.user",
                System.getenv().getOrDefault("DB_USER", DEFAULT_USER));
    }

    public static String getPassword() {
        if (configuredPassword != null) {
            return configuredPassword;
        }
        return System.getProperty("db.password",
                System.getenv().getOrDefault("DB_PASSWORD", DEFAULT_PASSWORD));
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