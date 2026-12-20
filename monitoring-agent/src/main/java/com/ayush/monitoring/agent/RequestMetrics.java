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
        // Clients can send any method name, so unknown ones share an entry.
        Endpoint endpoint = new Endpoint(METHODS.contains(method) ? method : "OTHER", path(route), status);
        REGISTRY.add(endpoint, new Endpoint("OTHER", "(other)", status), durationNanos, status >= 500);
    }

    static String path(Object route) {
        String path = route == null ? "(unmatched)" : route.toString();
        return path.length() > MAX_ROUTE_LENGTH ? path.substring(0, MAX_ROUTE_LENGTH) : path;
    }

    static Map<Endpoint, LatencyRegistry.Snapshot> drain() {
        return REGISTRY.drain();
    }
}
