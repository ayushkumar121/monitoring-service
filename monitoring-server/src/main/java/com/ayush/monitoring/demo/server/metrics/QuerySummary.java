package com.ayush.monitoring.demo.server.metrics;

/** One row of the database queries table on the service details page. */
public record QuerySummary(long id, String sql, long executions, double perMinute,
                           double avgMs, double p95Ms, double maxMs, double errorPercent) {}
