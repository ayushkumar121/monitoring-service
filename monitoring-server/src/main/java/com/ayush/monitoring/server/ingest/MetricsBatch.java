package com.ayush.monitoring.server.ingest;

import com.ayush.monitoring.server.apm.LatencyBuckets;
import com.ayush.monitoring.server.logs.LogLevel;
import com.ayush.monitoring.server.traffic.IpAddresses;
import com.fasterxml.jackson.annotation.JsonAlias;

import java.util.List;

/**
 * What an agent sends every 10 seconds. Older agents don't send queries, errors, logs, jvm, traffic or
 * transactions.
 */
public record MetricsBatch(String service, String instance, InstanceInfo instanceInfo, long windowStart,
                           List<Endpoint> endpoints, List<Query> queries, List<Error> errors, List<Log> logs,
                           Jvm jvm, Traffic traffic, List<Transaction> transactions) {

    private static final int MAX_ITEMS = 2_000;
    private static final int MAX_TRANSACTIONS = 200;
    private static final int MAX_SEGMENTS = 200;
    private static final int MAX_SOURCES = 2_500;

    public MetricsBatch {
        endpoints = endpoints == null ? List.of() : endpoints;
        queries = queries == null ? List.of() : queries;
        errors = errors == null ? List.of() : errors;
        logs = logs == null ? List.of() : logs;
        transactions = transactions == null ? List.of() : transactions;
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

    /**
     * A transaction kept whole, sent once a minute.
     *
     * @param method    an HTTP method, or JOB for a scheduled or async method
     * @param route     the matched pattern, such as /orders/{id}, or for a JOB the class and method
     * @param error     null if it didn't end with an exception
     * @param truncated whether there were more database calls than segments
     */
    public record Transaction(String id, String method, String route, long start, long durationMicros, int status,
                              long dbCalls, long dbMicros, long externalCalls, long externalMicros,
                              boolean truncated, TraceError error, List<Segment> segments) {

        boolean isValid() {
            return id != null && id.matches("[0-9a-f]{32}")
                    && hasLength(method, 10) && hasLength(route, 255)
                    && start > 0 && durationMicros >= 0 && status >= 100 && status <= 999
                    && dbCalls >= 0 && dbMicros >= 0 && externalCalls >= 0 && externalMicros >= 0
                    && (error == null || error.isValid())
                    && segments != null && segments.size() <= MAX_SEGMENTS
                    && segments.stream().allMatch(s -> s != null && s.isValid());
        }
    }

    /** @param fingerprint null if the agent didn't record it as an error, otherwise as in {@link Error} */
    public record TraceError(String fingerprint, String type, String message) {

        boolean isValid() {
            return (fingerprint == null || fingerprint.matches("[0-9a-f]{64}"))
                    && hasLength(type, 255) && (message == null || message.length() <= 1_000);
        }
    }

    /**
     * A database or outgoing HTTP call, or identical calls in a row, such as an N+1 loop's. Times are
     * from the start of the transaction.
     *
     * @param kind DB or HTTP. Null in traces saved before HTTP calls were traced, which are all DB
     * @param name   the SQL, or the HTTP method and URL. Called sql in those older traces
     * @param status the response's status code for HTTP calls, 0 if there was no response. Null for queries,
     *               and for calls from agents that didn't send it
     */
    public record Segment(String kind, @JsonAlias("sql") String name, long offsetMicros, long durationMicros,
                          long endMicros, long count, long errors, Integer status) {

        public static final String DB = "DB";
        public static final String HTTP = "HTTP";

        public Segment {
            kind = kind == null ? DB : kind;
        }

        boolean isValid() {
            return (DB.equals(kind) || HTTP.equals(kind)) && hasLength(name, 1_000) && offsetMicros >= 0 && durationMicros >= 0 && endMicros >= offsetMicros
                    && count > 0 && errors >= 0 && errors <= count
                    && (status == null || (status >= 0 && status <= 999));
        }
    }

    /**
     * The running copy of the app, as its agent describes it. Not sent by older agents or with logs.
     *
     * @param ip        null if the agent couldn't find one
     * @param startedAt when the JVM started, in epoch milliseconds
     */
    public record InstanceInfo(String name, String hostname, String ip, long pid, String jvmVersion,
                               String agentVersion, long startedAt) {

        boolean isValid() {
            return hasLength(name, 255) && hasLength(hostname, 255)
                    && (ip == null || IpAddresses.isValid(ip))
                    && pid >= 0 && hasLength(jvmVersion, 100) && hasLength(agentVersion, 50) && startedAt > 0;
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
                && (instanceInfo == null || instanceInfo.isValid())
                && endpoints.size() <= MAX_ITEMS && endpoints.stream().allMatch(e -> e != null && e.isValid())
                && queries.size() <= MAX_ITEMS && queries.stream().allMatch(q -> q != null && q.isValid())
                && errors.size() <= MAX_ITEMS && errors.stream().allMatch(e -> e != null && e.isValid())
                && logs.size() <= MAX_ITEMS && logs.stream().allMatch(l -> l != null && l.isValid())
                && (traffic == null || traffic.isValid())
                && transactions.size() <= MAX_TRANSACTIONS
                && transactions.stream().allMatch(t -> t != null && t.isValid());
    }

    private static boolean isValidLatency(long count, long totalMicros, long maxMicros, long[] buckets) {
        return count > 0 && totalMicros >= 0 && maxMicros >= 0
                && buckets != null && buckets.length == LatencyBuckets.COUNT;
    }

    private static boolean hasLength(String value, int max) {
        return value != null && !value.isBlank() && value.length() <= max;
    }
}
