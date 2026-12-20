package com.ayush.monitoring.agent;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** Sends the collected metrics to the server every 10 seconds. */
class MetricsReporter implements Runnable {

    private static final long INTERVAL_MS = 10_000;
    private static final long MINUTE_MS = 60_000;

    /** Five minutes of batches are kept while the server is down, then the oldest are dropped. */
    private static final int MAX_PENDING = 30;

    private final AgentConfig config;
    private final ServerClient client;
    private final ServiceRegistrar registrar;

    /** Tells apart several running copies of the same service, and makes retries safe. */
    private final String instance = UUID.randomUUID().toString();
    private final JvmMetrics jvmMetrics = new JvmMetrics();
    private final Deque<String> pending = new ArrayDeque<>();
    private long windowStart = System.currentTimeMillis();
    private long trafficMinute = windowStart / MINUTE_MS;
    private boolean warned;

    MetricsReporter(AgentConfig config, ServerClient client, ServiceRegistrar registrar) {
        this.config = config;
        this.client = client;
        this.registrar = registrar;
    }

    @Override
    public void run() {
        while (registrar.state() != ServiceRegistrar.State.REJECTED) {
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
        LogRecorder.disable();
    }

    /** @param last whether the app is shutting down, so nothing should be held back */
    synchronized void report(boolean last) {
        collect(last);
        if (registrar.state() == ServiceRegistrar.State.REGISTERED) {
            send();
        }
    }

    private void collect(boolean last) {
        long start = windowStart;
        // Always moves forward, so two batches never share a window even if the clock goes back.
        windowStart = Math.max(System.currentTimeMillis(), start + 1);

        String batch = toJson(start, traffic(last));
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

    /**
     * Traffic is sent once a minute instead of every 10 seconds, since there can be many addresses.
     * Null in between.
     */
    private String traffic(boolean last) {
        long minute = System.currentTimeMillis() / MINUTE_MS;
        if (minute == trafficMinute && !last) {
            return null;
        }
        long start = trafficMinute * MINUTE_MS;
        trafficMinute = minute;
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

    private String toJson(long start, String traffic) {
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
                        + ",\"message\":" + quoteOrNull(e.message())
                        + ",\"stackTrace\":" + ServerClient.quote(e.stackTrace())
                        + ",\"count\":" + e.count()
                        + ",\"lastSeen\":" + e.lastSeen() + "}")
                .collect(Collectors.joining(","));
        String logs = LogRecorder.drain().stream()
                .map(l -> "{\"level\":" + ServerClient.quote(l.level())
                        + ",\"time\":" + l.time()
                        + ",\"logger\":" + ServerClient.quote(l.logger())
                        + ",\"thread\":" + ServerClient.quote(l.thread())
                        + ",\"endpoint\":" + quoteOrNull(l.endpoint())
                        + ",\"message\":" + ServerClient.quote(l.message())
                        + ",\"stackTrace\":" + quoteOrNull(l.stackTrace()) + "}")
                .collect(Collectors.joining(","));
        JvmMetrics.Sample jvm = jvmMetrics.sample();

        return "{\"service\":" + ServerClient.quote(config.app())
                + ",\"instance\":" + ServerClient.quote(instance)
                + ",\"windowStart\":" + start
                + ",\"endpoints\":[" + endpoints + "]"
                + ",\"queries\":[" + queries + "]"
                + ",\"errors\":[" + errors + "]"
                + ",\"logs\":[" + logs + "]"
                + ",\"traffic\":" + traffic
                + ",\"jvm\":{\"heapUsed\":" + jvm.heapUsed()
                + ",\"heapMax\":" + jvm.heapMax()
                + ",\"nonHeapUsed\":" + jvm.nonHeapUsed()
                + ",\"threads\":" + jvm.threads()
                + ",\"gcCount\":" + jvm.gcCount()
                + ",\"gcMillis\":" + jvm.gcMillis()
                + ",\"cpuPercent\":" + jvm.cpuPercent() + "}}";
    }

    private static String quoteOrNull(String value) {
        return value == null ? "null" : ServerClient.quote(value);
    }

    private static String latency(LatencyRegistry.Snapshot s) {
        return "\"count\":" + s.count()
                + ",\"totalMicros\":" + s.totalMicros()
                + ",\"maxMicros\":" + s.maxMicros()
                + ",\"buckets\":" + Arrays.toString(s.buckets());
    }
}
