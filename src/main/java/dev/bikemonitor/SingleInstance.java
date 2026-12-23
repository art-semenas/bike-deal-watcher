package dev.bikemonitor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;

/**
 * Only one copy of the app may work: two would send twice as many requests to the site. The copy that works holds a
 * PostgreSQL advisory lock, which the database frees by itself when that copy stops or crashes.
 */
public final class SingleInstance implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(SingleInstance.class);
    private static final long LOCK_KEY = 20261223L;
    private static final long RETRY_MS = 5_000;
    private static final long CHECK_MS = 30_000;
    private static final int LOG_EVERY = 12;

    private final String url;
    private final Properties login = new Properties();
    private Connection connection;

    public SingleInstance(String url, String user, String password) {
        this.url = url;
        login.setProperty("user", user);
        login.setProperty("password", password);
        login.setProperty("loginTimeout", "10");
        login.setProperty("ApplicationName", "bike-monitor lock");
    }

    /** Returns when this copy may work. Runs before Liquibase and the schedules. */
    static void waitForTurn(Environment env) {
        SingleInstance instance = new SingleInstance(env.getRequiredProperty("spring.datasource.url"),
                env.getRequiredProperty("spring.datasource.username"), env.getRequiredProperty("spring.datasource.password"));
        for (int attempt = 0; ; attempt++) {
            String problem;
            try {
                if (instance.acquire()) {
                    break;
                }
                problem = "Another copy of the app is running (Docker or mvn spring-boot:run). Stop one of them";
            } catch (SQLException e) {
                problem = "The database does not answer, is Docker running? " + e.getMessage();
            }
            if (attempt % LOG_EVERY == 0) {
                log.warn("Waiting. {}", problem);
            }
            pause(RETRY_MS);
        }
        Thread watcher = new Thread(instance::keep, "single-instance");
        watcher.setDaemon(true);
        watcher.start();
    }

    /** True when this copy holds the lock. */
    public boolean acquire() throws SQLException {
        if (connection != null && connection.isValid(5)) {
            return true;
        }
        close();
        Connection fresh = DriverManager.getConnection(url, login);
        try (Statement st = fresh.createStatement();
             ResultSet rs = st.executeQuery("SELECT pg_try_advisory_lock(" + LOCK_KEY + ")")) {
            rs.next();
            if (rs.getBoolean(1)) {
                connection = fresh;
                return true;
            }
        } catch (SQLException e) {
            fresh.close();
            throw e;
        }
        fresh.close();
        return false;
    }

    /** A restart of the database frees the lock, so it has to be taken again. */
    private void keep() {
        while (true) {
            pause(CHECK_MS);
            try {
                if (!acquire()) {
                    log.error("Another copy of the app has started, stopping this one");
                    System.exit(1);
                }
            } catch (SQLException e) {
                log.warn("The database does not answer: {}", e.getMessage());
            }
        }
    }

    @Override
    public void close() {
        if (connection != null) {
            try {
                connection.close();
            } catch (SQLException e) {
                log.debug("Closing the lock connection failed", e);
            }
            connection = null;
        }
    }

    private static void pause(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for the database lock", e);
        }
    }
}
