package com.ayush.monitoring.demo.server.metrics;

/** One point on the JVM charts, averaged over the running copies of the service. Null without data. */
public record JvmPoint(long startMs, Double cpuPercent, Double heapUsedMb, Double heapMaxMb,
                       Double nonHeapUsedMb, Double threads, Double gcMillisPerMinute) {

    static JvmPoint empty(long startMs) {
        return new JvmPoint(startMs, null, null, null, null, null, null);
    }
}
