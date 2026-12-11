package com.cit.erp.core;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * One SQLite connection shared by the whole app, guarded by a lock.
 * SQLite allows a single writer anyway, and this app serves one department,
 * so one serialized connection is simple and safe. Nested {@link #tx} calls
 * join the outer transaction.
 */
public final class Db implements AutoCloseable {
    private final Connection conn;
    private final ReentrantLock lock = new ReentrantLock();
    private int depth = 0;

    public Db(Path file) {
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            conn = DriverManager.getConnection("jdbc:sqlite:" + file.toAbsolutePath());
            try (Statement st = conn.createStatement()) {
                st.execute("PRAGMA journal_mode = WAL");
                st.execute("PRAGMA synchronous = NORMAL");
                st.execute("PRAGMA foreign_keys = ON");
                st.execute("PRAGMA temp_store = MEMORY");
                st.execute("PRAGMA cache_size = -32000");
                st.execute("PRAGMA busy_timeout = 10000");
            }
        } catch (Exception e) {
            throw new ErpException("Could not open the database file: " + e.getMessage(), e);
        }
    }

    /* ------------------------------ queries ------------------------------ */

    public List<Map<String, Object>> query(String sql, Object... params) {
        lock.lock();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            bind(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                ResultSetMetaData md = rs.getMetaData();
                int cols = md.getColumnCount();
                List<Map<String, Object>> rows = new ArrayList<>();
                while (rs.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (int i = 1; i <= cols; i++) row.put(md.getColumnLabel(i), rs.getObject(i));
                    rows.add(row);
                }
                return rows;
            }
        } catch (SQLException e) {
            throw wrap(e);
        } finally {
            lock.unlock();
        }
    }

    /** First row, or null. */
    public Map<String, Object> one(String sql, Object... params) {
        List<Map<String, Object>> rows = query(sql, params);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** First column of the first row as a long (0 when there is no row). */
    public long count(String sql, Object... params) {
        Map<String, Object> row = one(sql, params);
        if (row == null || row.isEmpty()) return 0;
        Object v = row.values().iterator().next();
        return v == null ? 0 : ((Number) v).longValue();
    }

    /** Runs INSERT/UPDATE/DELETE; returns the number of changed rows. */
    public int exec(String sql, Object... params) {
        lock.lock();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            bind(ps, params);
            return ps.executeUpdate();
        } catch (SQLException e) {
            throw wrap(e);
        } finally {
            lock.unlock();
        }
    }

    /** Runs an INSERT and returns the new row id. */
    public long insert(String sql, Object... params) {
        lock.lock();
        try {
            exec(sql, params);
            return count("SELECT last_insert_rowid()");
        } finally {
            lock.unlock();
        }
    }

    /** Runs several statements separated by semicolons (used for the schema). */
    public void script(String sqlScript) {
        lock.lock();
        try (Statement st = conn.createStatement()) {
            for (String part : sqlScript.split(";")) {
                if (!part.trim().isEmpty()) st.execute(part);
            }
        } catch (SQLException e) {
            throw wrap(e);
        } finally {
            lock.unlock();
        }
    }

    /** Runs the work as one transaction: all changes are saved, or none. */
    public <T> T tx(Supplier<T> work) {
        lock.lock();
        try {
            if (depth > 0) return work.get();
            depth++;
            try {
                conn.setAutoCommit(false);
                T result = work.get();
                conn.commit();
                return result;
            } catch (SQLException e) {
                rollbackQuietly();
                throw wrap(e);
            } catch (RuntimeException e) {
                rollbackQuietly();
                throw e;
            } finally {
                try {
                    conn.setAutoCommit(true);
                } catch (SQLException ignored) {
                    // connection is already unusable; nothing more to do
                }
                depth--;
            }
        } finally {
            lock.unlock();
        }
    }

    /** Same as {@link #tx(Supplier)} for work that returns nothing. */
    public void txRun(Runnable work) {
        tx(() -> {
            work.run();
            return null;
        });
    }

    private void rollbackQuietly() {
        try {
            conn.rollback();
        } catch (SQLException ignored) {
            // nothing to roll back
        }
    }

    /* ------------------------------- helpers ------------------------------ */

    private static void bind(PreparedStatement ps, Object[] params) throws SQLException {
        for (int i = 0; i < params.length; i++) {
            Object p = params[i];
            if (p == null) ps.setObject(i + 1, null);
            else if (p instanceof Boolean) ps.setInt(i + 1, ((Boolean) p) ? 1 : 0);
            else if (p instanceof Double && ((Double) p).isNaN()) ps.setObject(i + 1, null);
            else ps.setObject(i + 1, p);
        }
    }

    /** Keeps the readable part of SQLite's message, e.g. "UNIQUE constraint failed: students.register_no". */
    static ErpException wrap(SQLException e) {
        String message = String.valueOf(e.getMessage());
        int open = message.lastIndexOf('(');
        int close = message.lastIndexOf(')');
        if (message.contains("constraint failed") && open >= 0 && close > open) {
            message = message.substring(open + 1, close);
        }
        return new ErpException(message, e);
    }

    @Override
    public void close() {
        lock.lock();
        try {
            conn.close();
        } catch (SQLException ignored) {
            // closing on shutdown
        } finally {
            lock.unlock();
        }
    }
}
