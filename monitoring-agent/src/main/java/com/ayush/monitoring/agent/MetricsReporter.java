package com.ayush.monitoring.agent;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.UUID;
import java.util.stream.Collectors;

/** Sends the collected metrics to the server every 10 seconds. */
class MetricsReporter implements Runnable {

    private static final long INTERVAL_MS = 10_000;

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
                report();
            } catch (RuntimeException e) {
                warnOnce("could not report metrics: " + e);
            }
        }
        LatencyRegistry.disable();
        ErrorMetrics.disable();
    }

    synchronized void report() {
        collect();
        if (registrar.state() == ServiceRegistrar.State.REGISTERED) {
            send();
        }
    }

    private void collect() {
        long start = windowStart;
        // Always moves forward, so two batches never share a window even if the clock goes back.
        windowStart = Math.max(System.currentTimeMillis(), start + 1);

        String batch = toJson(start);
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

    private String toJson(long start) {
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

        return "{\"service\":" + ServerClient.quote(config.app())
                + ",\"instance\":" + ServerClient.quote(instance)
                + ",\"windowStart\":" + start
                + ",\"endpoints\":[" + endpoints + "]"
                + ",\"queries\":[" + queries + "]"
                + ",\"errors\":[" + errors + "]"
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
