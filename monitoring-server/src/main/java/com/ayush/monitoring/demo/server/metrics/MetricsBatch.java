package com.ayush.monitoring.demo.server.metrics;

import java.util.List;

/** What an agent sends every 10 seconds. Older agents don't send queries, errors or jvm. */
public record MetricsBatch(String service, String instance, long windowStart,
                           List<Endpoint> endpoints, List<Query> queries, List<Error> errors, Jvm jvm) {

    private static final int MAX_ITEMS = 2_000;

    public MetricsBatch {
        endpoints = endpoints == null ? List.of() : endpoints;
        queries = queries == null ? List.of() : queries;
        errors = errors == null ? List.of() : errors;
    }

    public record Endpoint(String method, String route, int status,
                           long count, long totalMicros, long maxMicros, long[] buckets) {

        boolean isValid() {
            return hasLength(method, 10) && hasLength(route, 255)
                    && status >= 100 && status <= 999
                    && isValidLatency(count, totalMicros, maxMicros, buckets);
        }
    }

    public record Query(String sql, long errors, long count, long totalMicros, long maxMicros, long[] buckets) {

        boolean isValid() {
            return hasLength(sql, 1_000) && errors >= 0 && errors <= count
                    && isValidLatency(count, totalMicros, maxMicros, buckets);
        }
    }

    /** @param message null if there is none, or if the agent doesn't send messages */
    public record Error(String fingerprint, String type, String location, String message, String stackTrace,
                        long count, long lastSeen) {

        boolean isValid() {
            return fingerprint != null && fingerprint.matches("[0-9a-f]{64}")
                    && hasLength(type, 255) && hasLength(location, 300)
                    && (message == null || message.length() <= 1_000)
                    && stackTrace != null && stackTrace.length() <= 10_000
                    && count > 0 && lastSeen > 0;
        }
    }

    public record Jvm(long heapUsed, long heapMax, long nonHeapUsed, int threads,
                      long gcCount, long gcMillis, Double cpuPercent) {}

    public boolean isValid() {
        return hasLength(service, 100) && hasLength(instance, 36) && windowStart > 0
                && endpoints.size() <= MAX_ITEMS && endpoints.stream().allMatch(e -> e != null && e.isValid())
                && queries.size() <= MAX_ITEMS && queries.stream().allMatch(q -> q != null && q.isValid())
                && errors.size() <= MAX_ITEMS && errors.stream().allMatch(e -> e != null && e.isValid());
    }

    private static boolean isValidLatency(long count, long totalMicros, long maxMicros, long[] buckets) {
        return count > 0 && totalMicros >= 0 && maxMicros >= 0
                && buckets != null && buckets.length == LatencyBuckets.COUNT;
    }

    private static boolean hasLength(String value, int max) {
        return value != null && !value.isBlank() && value.length() <= max;
    }
}
