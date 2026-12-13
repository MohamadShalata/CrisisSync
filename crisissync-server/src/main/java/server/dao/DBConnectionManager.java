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


    private DBConnectionManager() {
        // Utility class; prevent instantiation
    }

    public static String getUrl() {
        return System.getenv().getOrDefault("DB_URL", DEFAULT_URL);
    }

    public static String getUser() {
        return System.getenv().getOrDefault("DB_USER", DEFAULT_USER);
    }


    /**
     * Retrieves the MySQL password from the DB_PASSWORD environment variable.
     *
     * Before running ServerApplication or database-related tests,
     * configure DB_PASSWORD with your local MySQL password
     * under Run -> Edit Configurations -> Environment variables.
     *
     * Client applications do not require database credentials.
     * The password is intentionally not hardcoded for security reasons.
     */
    public static String getPassword() {

        // Retrieve the database password from the environment
        String password = System.getenv("DB_PASSWORD");

        // Ensure that the database password has been configured
        if (password == null) {
            throw new IllegalStateException(
                    "DB_PASSWORD environment variable is not configured."
            );
        }

        return password;
    }

    public static Connection getConnection() throws SQLException {
        return DriverManager.getConnection(getUrl(), getUser(), getPassword());
    }

    public static void beginTransaction(Connection conn) throws SQLException {
        if (conn != null) {
            conn.setAutoCommit(false);
        }
    }

    public static void commit(Connection conn) throws SQLException {
        if (conn != null) {
            conn.commit();
        }
    }

    public static void rollback(Connection conn) throws SQLException {
        if (conn != null) {
            conn.rollback();
        }
    }
}