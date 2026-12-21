package com.ayush.monitoring.agent;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/** SQL queries by statement text. Public because code inlined into JDBC drivers and pools calls it. */
public final class QueryMetrics {

    private static final int MAX_CACHED = 1_000;
    private static final int MAX_CACHED_LENGTH = 10_000;

    private static final LatencyRegistry<String> REGISTRY = new LatencyRegistry<>(1_000);
    private static final Map<String, String> NORMALIZED = new ConcurrentHashMap<>();

    private static final int MAX_PREPARED = 10_000;
    private static final Map<Object, String> PREPARED_SQL = Collections.synchronizedMap(new WeakHashMap<>());
    private static final ThreadLocal<int[]> DEPTH = ThreadLocal.withInitial(() -> new int[1]);

    private QueryMetrics() {}

    /** Called when a connection returns a prepared statement, since JDBC can't read its SQL back. */
    public static void rememberSql(Object statement, String sql) {
        if (statement != null && sql != null && PREPARED_SQL.size() < MAX_PREPARED) {
            PREPARED_SQL.put(statement, sql);
        }
    }

    /** The SQL a prepared statement was created with, or "(batch)" for a plain statement's executeBatch(). */
    public static String sqlOf(Object statement) {
        String sql = PREPARED_SQL.get(statement);
        return sql != null ? sql : "(batch)";
    }

    public static boolean isNested() {
        return DEPTH.get()[0] > 0;
    }

    /** Returns the start time. Every call must be followed by {@link #exit}. */
    public static long enter() {
        DEPTH.get()[0]++;
        return System.nanoTime();
    }

    /** @param sql null to ignore this call, as for nested ones */
    public static void exit(String sql, long startNanos, boolean error) {
        long duration = System.nanoTime() - startNanos;
        int[] depth = DEPTH.get();
        depth[0] = Math.max(0, depth[0] - 1);
        if (sql != null) {
            String normalized = normalize(sql);
            REGISTRY.add(normalized, "(other)", duration, error);
            TransactionTracer.query(normalized, startNanos, duration, error);
        }
    }

    static Map<String, LatencyRegistry.Snapshot> drain() {
        return REGISTRY.drain();
    }

    private static String normalize(String sql) {
        String normalized = NORMALIZED.get(sql);
        if (normalized == null) {
            normalized = SqlNormalizer.normalize(sql);
            if (NORMALIZED.size() < MAX_CACHED && sql.length() <= MAX_CACHED_LENGTH) {
                NORMALIZED.put(sql, normalized);
            }
        }
        return normalized;
    }
}
