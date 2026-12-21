package com.ayush.monitoring.agent;

import java.util.Map;
import java.util.Set;

/** HTTP requests by method, route and status. Public because code inlined into DispatcherServlet calls it. */
public final class RequestMetrics {

    private static final int MAX_ROUTE_LENGTH = 255;
    private static final Set<String> METHODS =
            Set.of("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS");

    private static final LatencyRegistry<Endpoint> REGISTRY = new LatencyRegistry<>(1_000);

    private RequestMetrics() {}

    record Endpoint(String method, String route, int status) {}

    /** @param route the matched pattern, e.g. /orders/{id}, or null if nothing matched */
    public static void record(String method, Object route, int status, long durationNanos) {
        add(new Endpoint(method(method), path(route), status), durationNanos);
    }

    /** A run of a scheduled or async method, as a transaction named like OrderJob.cleanup. */
    static void recordBackground(String name, int status, long durationNanos) {
        add(new Endpoint(TransactionTracer.BACKGROUND, name, status), durationNanos);
    }

    private static void add(Endpoint endpoint, long durationNanos) {
        REGISTRY.add(endpoint, new Endpoint("OTHER", "(other)", endpoint.status()), durationNanos,
                endpoint.status() >= 500);
    }

    /** Clients can send any method name, so unknown ones share an entry. */
    static String method(String method) {
        return METHODS.contains(method) ? method : "OTHER";
    }

    static String path(Object route) {
        String path = route == null ? "(unmatched)" : route.toString();
        return path.length() > MAX_ROUTE_LENGTH ? path.substring(0, MAX_ROUTE_LENGTH) : path;
    }

    static Map<Endpoint, LatencyRegistry.Snapshot> drain() {
        return REGISTRY.drain();
    }
}
