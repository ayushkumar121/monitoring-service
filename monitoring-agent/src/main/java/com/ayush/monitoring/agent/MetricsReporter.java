package com.ayush.monitoring.agent;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.Map;
import java.util.stream.Collectors;

/** Sends the collected metrics to the server every 10 seconds. */
class MetricsReporter implements Runnable {

    private static final long INTERVAL_MS = 10_000;
    private static final long MINUTE_MS = 60_000;

    /** Five minutes of batches are kept while the server is down, then the oldest are dropped. */
    private static final int MAX_PENDING = 30;

    private final AgentConfig config;
    private final ServerClient client;

    /** Tells apart several running copies of the same service, and makes retries safe. */
    private final String instance;
    private final JvmMetrics jvmMetrics = new JvmMetrics();
    private InstanceInfo instanceInfo;
    private final Deque<String> pending = new ArrayDeque<>();
    private long windowStart = System.currentTimeMillis();
    private long trafficMinute = windowStart / MINUTE_MS;
    private boolean warned;

    MetricsReporter(AgentConfig config, ServerClient client, String instance) {
        this.config = config;
        this.client = client;
        this.instance = instance;
    }

    @Override
    public void run() {
        while (!client.isRejected()) {
            try {
                Thread.sleep(INTERVAL_MS);
            } catch (InterruptedException e) {
                return;
            }
            try {
                report(false);
            } catch (RuntimeException e) {
                warnOnce("could not report metrics: " + e);
            }
        }
        LatencyRegistry.disable();
        ErrorMetrics.disable();
        TransactionTracer.disable();
    }

    /** @param last whether the app is shutting down, so nothing should be held back */
    synchronized void report(boolean last) {
        collect(last);
        if (!client.isRejected()) {
            send();
        }
    }

    private void collect(boolean last) {
        long start = windowStart;
        // Always moves forward, so two batches never share a window even if the clock goes back.
        windowStart = Math.max(System.currentTimeMillis(), start + 1);

        // Traffic and traces are sent once a minute instead of every 10 seconds, since there can be many.
        long minute = System.currentTimeMillis() / MINUTE_MS;
        boolean minuteEnded = minute != trafficMinute || last;
        long minuteStart = trafficMinute * MINUTE_MS;
        if (minuteEnded) {
            trafficMinute = minute;
        }
        String batch = toJson(start, minuteEnded ? traffic(minuteStart) : null,
                minuteEnded ? transactions() : "");
        if (pending.size() == MAX_PENDING) {
            pending.removeFirst();
        }
        pending.addLast(batch);
    }

    private void send() {
        while (!pending.isEmpty()) {
            int status;
            try {
                status = client.post("/api/metrics", pending.peekFirst());
            } catch (IOException e) {
                warnOnce("could not send metrics, will retry: " + e);
                return;
            }
            if (client.isRejected()) {
                return;
            }
            if (ServerClient.isSuccess(status)) {
                warned = false;
            } else if (ServerClient.isRetryable(status)) {
                warnOnce("could not send metrics, will retry: HTTP " + status);
                return;
            } else {
                warnOnce("metrics rejected, HTTP " + status);
            }
            pending.removeFirst();
        }
    }

    private void warnOnce(String message) {
        if (!warned) {
            MonitoringAgent.log(message);
            warned = true;
        }
    }

    /** The minute of traffic that starts at start, or null if there was none. */
    private static String traffic(long start) {
        TrafficMetrics.Snapshot traffic = TrafficMetrics.drain();
        if (traffic.isEmpty()) {
            return null;
        }
        return "{\"windowStart\":" + start
                + ",\"ips\":" + counts(traffic.ips())
                + ",\"userAgents\":" + counts(traffic.userAgents())
                + ",\"referrers\":" + counts(traffic.referrers()) + "}";
    }

    private static String counts(Map<String, LatencyRegistry.Snapshot> entries) {
        return entries.entrySet().stream()
                .map(e -> "{\"name\":" + ServerClient.quote(e.getKey())
                        + ",\"count\":" + e.getValue().count()
                        + ",\"errors\":" + e.getValue().errors() + "}")
                .collect(Collectors.joining(",", "[", "]"));
    }

    /** The traces kept in the last minute, as JSON items without the brackets. */
    private static String transactions() {
        return TransactionTracer.drain().stream()
                .map(MetricsReporter::trace)
                .collect(Collectors.joining(","));
    }

    private static String trace(TransactionTracer.Trace t) {
        String error = t.errorType == null ? "null"
                : "{\"fingerprint\":" + (t.errorFingerprint == null ? "null" : ServerClient.quote(t.errorFingerprint))
                + ",\"type\":" + ServerClient.quote(t.errorType)
                + ",\"message\":" + (t.errorMessage == null ? "null" : ServerClient.quote(t.errorMessage)) + "}";
        String segments = t.segments.stream()
                .map(s -> "{\"kind\":" + ServerClient.quote(s.kind)
                        + ",\"name\":" + ServerClient.quote(s.name)
                        + ",\"offsetMicros\":" + s.offsetMicros
                        + ",\"durationMicros\":" + s.durationMicros
                        + ",\"endMicros\":" + s.endMicros
                        + ",\"count\":" + s.count
                        + ",\"errors\":" + s.errors
                        + (TransactionTracer.HTTP.equals(s.kind) ? ",\"status\":" + s.status : "") + "}")
                .collect(Collectors.joining(",", "[", "]"));
        return "{\"id\":" + ServerClient.quote(t.id)
                + ",\"method\":" + ServerClient.quote(t.method)
                + ",\"route\":" + ServerClient.quote(t.route)
                + ",\"start\":" + t.startEpochMs
                + ",\"durationMicros\":" + t.durationMicros
                + ",\"status\":" + t.status
                + ",\"dbCalls\":" + t.dbCalls
                + ",\"dbMicros\":" + t.dbMicros
                + ",\"externalCalls\":" + t.externalCalls
                + ",\"externalMicros\":" + t.externalMicros
                + ",\"truncated\":" + t.truncated
                + ",\"error\":" + error
                + ",\"segments\":" + segments + "}";
    }

    private String toJson(long start, String traffic, String transactions) {
        String endpoints = RequestMetrics.drain().entrySet().stream()
                .map(e -> "{\"method\":" + ServerClient.quote(e.getKey().method())
                        + ",\"route\":" + ServerClient.quote(e.getKey().route())
                        + ",\"status\":" + e.getKey().status()
                        + "," + latency(e.getValue()) + "}")
                .collect(Collectors.joining(","));
        String queries = QueryMetrics.drain().entrySet().stream()
                .map(e -> "{\"sql\":" + ServerClient.quote(e.getKey())
                        + ",\"errors\":" + e.getValue().errors()
                        + "," + latency(e.getValue()) + "}")
                .collect(Collectors.joining(","));
        String errors = ErrorMetrics.drain().stream()
                .map(e -> "{\"fingerprint\":" + ServerClient.quote(e.fingerprint())
                        + ",\"type\":" + ServerClient.quote(e.type())
                        + ",\"location\":" + ServerClient.quote(e.location())
                        + ",\"message\":" + (e.message() == null ? null : ServerClient.quote(e.message()))
                        + ",\"stackTrace\":" + ServerClient.quote(e.stackTrace())
                        + ",\"count\":" + e.count()
                        + ",\"lastSeen\":" + e.lastSeen() + "}")
                .collect(Collectors.joining(","));
        JvmMetrics.Sample jvm = jvmMetrics.sample();
        if (instanceInfo == null) {
            instanceInfo = InstanceInfo.detect(config.instanceName());
        }

        return "{\"service\":" + ServerClient.quote(config.app())
                + ",\"instance\":" + ServerClient.quote(instance)
                + ",\"instanceInfo\":" + instanceInfo.toJson()
                + ",\"windowStart\":" + start
                + ",\"endpoints\":[" + endpoints + "]"
                + ",\"queries\":[" + queries + "]"
                + ",\"errors\":[" + errors + "]"
                + ",\"transactions\":[" + transactions + "]"
                + ",\"traffic\":" + traffic
                + ",\"jvm\":{\"heapUsed\":" + jvm.heapUsed()
                + ",\"heapMax\":" + jvm.heapMax()
                + ",\"nonHeapUsed\":" + jvm.nonHeapUsed()
                + ",\"threads\":" + jvm.threads()
                + ",\"gcCount\":" + jvm.gcCount()
                + ",\"gcMillis\":" + jvm.gcMillis()
                + ",\"cpuPercent\":" + jvm.cpuPercent() + "}}";
    }

    private static String latency(LatencyRegistry.Snapshot s) {
        return "\"count\":" + s.count()
                + ",\"totalMicros\":" + s.totalMicros()
                + ",\"maxMicros\":" + s.maxMicros()
                + ",\"buckets\":" + Arrays.toString(s.buckets());
    }
}
