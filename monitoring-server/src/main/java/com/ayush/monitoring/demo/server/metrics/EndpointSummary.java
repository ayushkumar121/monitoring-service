package com.ayush.monitoring.demo.server.metrics;

/** One row of the transactions table on the service details page. A JOB is a scheduled or async method. */
public record EndpointSummary(String method, String route, long requests, double requestsPerMinute,
                              double avgMs, double p95Ms, double maxMs, double errorPercent) {}
