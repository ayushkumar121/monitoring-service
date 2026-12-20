package com.ayush.monitoring.agent;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** SQL queries by statement text. Public because code inlined into the MySQL driver calls it. */
public final class QueryMetrics {

    private static final int MAX_CACHED = 1_000;
    private static final int MAX_CACHED_LENGTH = 10_000;

    private static final LatencyRegistry<String> REGISTRY = new LatencyRegistry<>(1_000);
    private static final Map<String, String> NORMALIZED = new ConcurrentHashMap<>();

    /** The driver's execute methods call each other, so only the outermost call on a thread counts. */
    private static final ThreadLocal<int[]> DEPTH = ThreadLocal.withInitial(() -> new int[1]);

    private QueryMetrics() {}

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
            REGISTRY.add(normalize(sql), "(other)", duration, error);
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
