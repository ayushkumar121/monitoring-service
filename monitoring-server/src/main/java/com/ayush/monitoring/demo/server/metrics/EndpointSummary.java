package com.ayush.monitoring.demo.server.metrics;

/** One row of the endpoints table on the service details page. */
public record EndpointSummary(String method, String route, long requests, double requestsPerMinute,
                              double avgMs, double p95Ms, double maxMs, double errorPercent) {}
