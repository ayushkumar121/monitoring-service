package com.ayush.monitoring.demo.server.traffic;

/** One point on the chart and trend lines of the traffic page. The percentage is null without requests. */
public record TrafficSummaryPoint(long startMs, double peoplePerMinute, double botsPerMinute, double requestsPerMinute,
                                  Double botPercent, long uniqueIps, long countries) {}
