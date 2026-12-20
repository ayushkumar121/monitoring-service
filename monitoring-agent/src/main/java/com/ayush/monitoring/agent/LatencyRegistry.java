package com.ayush.monitoring.agent;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** In-memory counts and durations for each key, e.g. each endpoint, SQL query or IP address. */
final class LatencyRegistry<K> {

    /** Upper bounds in ms; a last bucket holds everything slower. Must match LatencyBuckets on the server. */
    private static final long[] BUCKETS_MS = {5, 10, 25, 50, 100, 250, 500, 1_000, 2_500, 5_000, 10_000};

    private static volatile boolean enabled = true;

    private final Map<K, Stats> entries = new ConcurrentHashMap<>();
    private final int maxKeys;

    /** @param maxKeys stops unusual apps from growing memory without limit */
    LatencyRegistry(int maxKeys) {
        this.maxKeys = maxKeys;
    }

    record Snapshot(long count, long errors, long totalMicros, long maxMicros, long[] buckets) {}

    /** @param overflow used instead of a new key once there are too many */
    void add(K key, K overflow, long durationNanos, boolean error) {
        long micros = Math.max(0, durationNanos / 1_000);
        while (enabled) {
            Stats stats = entries.get(key);
            if (stats == null) {
                K target = entries.size() < maxKeys ? key : overflow;
                stats = entries.computeIfAbsent(target, k -> new Stats());
            }
            if (stats.add(micros, error)) {
                return;
            }
        }
    }

    /** Returns everything added since the last call and starts again from zero. Unused keys are forgotten. */
    Map<K, Snapshot> drain() {
        Map<K, Snapshot> snapshots = new HashMap<>();
        entries.forEach((key, stats) -> {
            Snapshot snapshot = stats.drain();
            if (snapshot == null) {
                entries.remove(key, stats);
            } else {
                snapshots.put(key, snapshot);
            }
        });
        return snapshots;
    }

    /** Stops collecting in all registries. */
    static void disable() {
        enabled = false;
    }

    private static final class Stats {
        private long count;
        private long errors;
        private long totalMicros;
        private long maxMicros;
        private long[] buckets = new long[BUCKETS_MS.length + 1];
        private boolean removed;

        /** Returns false if this entry was just removed, so the caller must get a new one. */
        synchronized boolean add(long micros, boolean error) {
            if (removed) {
                return false;
            }
            count++;
            if (error) {
                errors++;
            }
            totalMicros += micros;
            maxMicros = Math.max(maxMicros, micros);
            int i = 0;
            while (i < BUCKETS_MS.length && micros > BUCKETS_MS[i] * 1_000) {
                i++;
            }
            buckets[i]++;
            return true;
        }

        synchronized Snapshot drain() {
            if (count == 0) {
                removed = true;
                return null;
            }
            Snapshot snapshot = new Snapshot(count, errors, totalMicros, maxMicros, buckets);
            count = 0;
            errors = 0;
            totalMicros = 0;
            maxMicros = 0;
            buckets = new long[BUCKETS_MS.length + 1];
            return snapshot;
        }
    }
}
