package com.ayush.monitoring.demo.server.metrics;

/** One point on the chart of an error. */
public record ErrorPoint(long startMs, long occurrences, double perMinute) {}
