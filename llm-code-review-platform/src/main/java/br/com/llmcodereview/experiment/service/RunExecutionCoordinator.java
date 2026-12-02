package br.com.llmcodereview.experiment.service;

import org.springframework.stereotype.Component;
import javax.sql.DataSource;
import java.sql.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/** Session advisory locks survive request threads and are released by PostgreSQL on process death. */
@Component
public class RunExecutionCoordinator {
    private final DataSource source;
    private final Map<String, Lease> owned = new ConcurrentHashMap<>();
    private static final Set<String> TEST_LOCKS = ConcurrentHashMap.newKeySet();
    public RunExecutionCoordinator(DataSource source) { this.source = source; }

    public synchronized Optional<Lease> tryAcquire(String runId) {
        if (owned.containsKey(runId)) return Optional.empty();
        Connection connection = null;
        try {
            connection = source.getConnection();
            String product = connection.getMetaData().getDatabaseProductName();
            long key = key(runId);
            String testKey = connection.getMetaData().getURL() + ":" + runId;
            boolean postgres = product.equals("PostgreSQL");
            boolean acquired;
            if (postgres) {
                try (var statement = connection.prepareStatement("SELECT pg_try_advisory_lock(?)")) {
                    statement.setLong(1, key);
                    try (var rows = statement.executeQuery()) { rows.next(); acquired = rows.getBoolean(1); }
                }
            } else if (product.equals("H2")) {
                acquired = TEST_LOCKS.add(testKey);
            } else throw new IllegalStateException("Run locking requires PostgreSQL (or H2 for local tests)");
            if (!acquired) { connection.close(); return Optional.empty(); }
            var lease = new Lease(runId, connection, postgres, key, testKey);
            owned.put(runId, lease);
            return Optional.of(lease);
        } catch (Exception ex) {
            if (connection != null) try { connection.close(); } catch (SQLException ignored) { }
            throw new IllegalStateException("Cannot acquire execution lock", ex);
        }
    }
    public void acquire(String runId) {
        if (tryAcquire(runId).isEmpty())
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,
                    "This Run ID is already executing; duplicate resume rejected");
    }
    public void assertOwned(String runId) {
        var lease = owned.get(runId);
        try {
            if (lease == null || lease.closed.get() || !lease.connection.isValid(2))
                throw new IllegalStateException("Execution lock lost; stop and resume after recovery");
        } catch (SQLException ex) { throw new IllegalStateException("Cannot validate execution lock", ex); }
    }
    public void release(String runId) { var lease = owned.get(runId); if (lease != null) lease.close(); }
    private long key(String value) {
        try { return ByteBuffer.wrap(MessageDigest.getInstance("SHA-256")
                .digest(("context-crbench-run:" + value).getBytes(StandardCharsets.UTF_8))).getLong(); }
        catch (Exception ex) { throw new IllegalStateException(ex); }
    }
    public final class Lease implements AutoCloseable {
        private final String runId, testKey;
        private final Connection connection;
        private final boolean postgres;
        private final long key;
        private final AtomicBoolean closed = new AtomicBoolean();
        private Lease(String runId, Connection connection, boolean postgres, long key, String testKey) {
            this.runId=runId; this.connection=connection; this.postgres=postgres; this.key=key; this.testKey=testKey;
        }
        @Override public void close() {
            if (!closed.compareAndSet(false, true)) return;
            try {
                if (postgres) try (var statement = connection.prepareStatement("SELECT pg_advisory_unlock(?)")) {
                    statement.setLong(1, key); statement.execute();
                }
                else TEST_LOCKS.remove(testKey);
            } catch (SQLException ex) {
                // Never return a pooled session with a leaked advisory lock.
                try { connection.abort(Runnable::run); } catch (SQLException ignored) { }
            } finally {
                try { connection.close(); } catch (SQLException ignored) { }
                owned.remove(runId, this);
            }
        }
    }
}
