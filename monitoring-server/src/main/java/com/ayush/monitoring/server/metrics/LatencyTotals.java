package com.ayush.monitoring.server.metrics;

/** All requests of a service in a period. Null without requests. */
record LatencyTotals(long requests, Double p95Ms, Double errorPercent) {}
