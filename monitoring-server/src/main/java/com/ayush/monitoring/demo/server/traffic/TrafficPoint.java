package com.ayush.monitoring.demo.server.traffic;

/** One point on the charts of a single country, IP address and so on. The percentage is null without requests. */
public record TrafficPoint(long startMs, long requests, double perMinute, Double errorPercent) {}
