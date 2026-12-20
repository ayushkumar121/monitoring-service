package com.ayush.monitoring.demo.server.metrics;

import com.ayush.monitoring.demo.server.logs.LogLevel;
import com.ayush.monitoring.demo.server.traffic.IpAddresses;

import java.util.List;

/** What an agent sends every 10 seconds. Older agents don't send queries, errors, logs, jvm or traffic. */
public record MetricsBatch(String service, String instance, long windowStart,
                           List<Endpoint> endpoints, List<Query> queries, List<Error> errors, List<Log> logs,
                           Jvm jvm, Traffic traffic) {

    private static final int MAX_ITEMS = 2_000;
    private static final int MAX_SOURCES = 2_500;

    public MetricsBatch {
        endpoints = endpoints == null ? List.of() : endpoints;
        queries = queries == null ? List.of() : queries;
        errors = errors == null ? List.of() : errors;
        logs = logs == null ? List.of() : logs;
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

    /** @param message null if there is none */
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

    /**
     * @param endpoint   null outside of requests
     * @param stackTrace null without an exception
     */
    public record Log(LogLevel level, long time, String logger, String thread, String endpoint,
                      String message, String stackTrace) {

        boolean isValid() {
            return level != null && level != LogLevel.OFF && time > 0
                    && logger != null && logger.length() <= 255
                    && thread != null && thread.length() <= 255
                    && (endpoint == null || endpoint.length() <= 255)
                    && message != null && message.length() <= 5_000
                    && (stackTrace == null || stackTrace.length() <= 12_000);
        }
    }

    public record Jvm(long heapUsed, long heapMax, long nonHeapUsed, int threads,
                      long gcCount, long gcMillis, Double cpuPercent) {}

    /** Only sent once a minute, for the minute that starts at windowStart. */
    public record Traffic(long windowStart, List<Source> ips, List<Source> userAgents, List<Source> referrers) {

        public Traffic {
            ips = ips == null ? List.of() : ips;
            userAgents = userAgents == null ? List.of() : userAgents;
            referrers = referrers == null ? List.of() : referrers;
        }

        boolean isValid() {
            return windowStart > 0
                    && isValid(ips, 45) && ips.stream().allMatch(ip -> IpAddresses.isValid(ip.name()))
                    && isValid(userAgents, 300) && isValid(referrers, 255)
                    && referrers.stream().allMatch(r -> r.name().matches("[\\x20-\\x7e]*"));
        }

        private static boolean isValid(List<Source> sources, int maxLength) {
            return sources.size() <= MAX_SOURCES && sources.stream().allMatch(s -> s != null
                    && s.name() != null && s.name().length() <= maxLength
                    && s.count() > 0 && s.errors() >= 0 && s.errors() <= s.count());
        }
    }

    /** @param name an IP address, User-Agent header or referring domain. The last two can be empty */
    public record Source(String name, long count, long errors) {}

    public boolean isValid() {
        return hasLength(service, 100) && hasLength(instance, 36) && windowStart > 0
                && endpoints.size() <= MAX_ITEMS && endpoints.stream().allMatch(e -> e != null && e.isValid())
                && queries.size() <= MAX_ITEMS && queries.stream().allMatch(q -> q != null && q.isValid())
                && errors.size() <= MAX_ITEMS && errors.stream().allMatch(e -> e != null && e.isValid())
                && logs.size() <= MAX_ITEMS && logs.stream().allMatch(l -> l != null && l.isValid())
                && (traffic == null || traffic.isValid());
    }

    private static boolean isValidLatency(long count, long totalMicros, long maxMicros, long[] buckets) {
        return count > 0 && totalMicros >= 0 && maxMicros >= 0
                && buckets != null && buckets.length == LatencyBuckets.COUNT;
    }

    private static boolean hasLength(String value, int max) {
        return value != null && !value.isBlank() && value.length() <= max;
    }
}
