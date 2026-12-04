package com.hostelmess.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * HikariCP connection pool configuration for PostgreSQL.
 */
public final class DatabaseConfig {

    /** Maximum pool size = 20. */
    public static final int MAXIMUM_POOL_SIZE = 20;

    /** Connection timeout = 3000 ms. */
    public static final long CONNECTION_TIMEOUT_MS = 3000L;

    /** Query timeout = 5 seconds. */
    public static final int QUERY_TIMEOUT_SECONDS = 5;

    private static volatile HikariDataSource dataSource;

    private DatabaseConfig() {
    }

    public static synchronized DataSource getDataSource() {
        if (dataSource == null) {
            dataSource = createPool();
        }
        return dataSource;
    }

    private static HikariDataSource createPool() {
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(envOrDefault("HMM_JDBC_URL",
                "jdbc:postgresql://localhost:5432/hostel_mess"));
        config.setUsername(envOrDefault("HMM_DB_USER", "postgres"));
        config.setPassword(envOrDefault("HMM_DB_PASSWORD", "postgres"));
        config.setMaximumPoolSize(MAXIMUM_POOL_SIZE);
        config.setConnectionTimeout(CONNECTION_TIMEOUT_MS);
        config.setPoolName("HostelMessHikariPool");
        config.setAutoCommit(true);

        HikariDataSource ds = new HikariDataSource(config);
        // Enforce statement query timeout of 5 seconds on every borrowed connection.
        ds.setConnectionInitSql("SET statement_timeout TO '5s'");
        return ds;
    }

    /**
     * Applies the 5-second query timeout to a Statement when connection-init SQL
     * is unavailable (e.g. in unit tests with a mock DataSource).
     */
    public static void applyQueryTimeout(Statement statement) throws SQLException {
        statement.setQueryTimeout(QUERY_TIMEOUT_SECONDS);
    }

    public static Connection getConnection() throws SQLException {
        return getDataSource().getConnection();
    }

    public static synchronized void shutdown() {
        if (dataSource != null) {
            dataSource.close();
            dataSource = null;
        }
    }

    private static String envOrDefault(String key, String defaultValue) {
        String value = System.getenv(key);
        return (value == null || value.isBlank()) ? defaultValue : value;
    }
}
