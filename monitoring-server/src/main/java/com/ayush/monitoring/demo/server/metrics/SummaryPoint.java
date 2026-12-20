package com.ayush.monitoring.demo.server.metrics;

/** One point on the trend lines of the summary cards. Null when there were no requests. */
public record SummaryPoint(long startMs, Double p95Ms, double requestsPerMinute, Double errorPercent, long errors) {}
