package com.ayush.monitoring.agent;

import java.io.IOException;
import java.util.List;
import java.util.stream.Collectors;

/** Sends log lines to the server every second, in as many batches as it takes. */
class LogReporter implements Runnable {

    private static final long INTERVAL_MS = 1_000;
    private static final long RETRY_MS = 10_000;

    private final AgentConfig config;
    private final ServerClient client;
    private final ServiceRegistrar registrar;
    private final String instance;

    /** The batch being sent, kept until the server has it. The rest waits in LogRecorder. */
    private String pending;
    private long lastStart;
    private boolean warned;

    LogReporter(AgentConfig config, ServerClient client, ServiceRegistrar registrar, String instance) {
        this.config = config;
        this.client = client;
        this.registrar = registrar;
        this.instance = instance;
    }

    @Override
    public void run() {
        boolean sent = true;
        while (registrar.state() != ServiceRegistrar.State.REJECTED) {
            try {
                Thread.sleep(sent ? INTERVAL_MS : RETRY_MS);
            } catch (InterruptedException e) {
                return;
            }
            try {
                sent = report();
            } catch (RuntimeException e) {
                warnOnce("could not report logs: " + e);
            }
        }
        LogRecorder.disable();
    }

    /** Returns false if the server isn't available, so there's no point in trying again right away. */
    synchronized boolean report() {
        if (registrar.state() != ServiceRegistrar.State.REGISTERED) {
            return true;
        }
        while (pending != null || (pending = next()) != null) {
            int status;
            try {
                status = client.post("/api/metrics", pending);
            } catch (IOException e) {
                warnOnce("could not send logs, will retry: " + e);
                return false;
            }
            if (ServerClient.isRetryable(status)) {
                warnOnce("could not send logs, will retry: HTTP " + status);
                return false;
            }
            if (ServerClient.isSuccess(status)) {
                warned = false;
            } else {
                warnOnce("logs rejected, HTTP " + status);
            }
            pending = null;
        }
        return true;
    }

    /** Null if there's nothing to send. */
    private String next() {
        List<LogRecorder.Snapshot> lines = LogRecorder.nextBatch();
        if (lines.isEmpty()) {
            return null;
        }
        // The server tells batches apart by their start, so no two can have the same.
        lastStart = Math.max(System.currentTimeMillis(), lastStart + 1);
        return "{\"service\":" + ServerClient.quote(config.app())
                + ",\"instance\":" + ServerClient.quote(instance)
                + ",\"windowStart\":" + lastStart
                + ",\"logs\":" + lines.stream().map(LogReporter::toJson).collect(Collectors.joining(",", "[", "]")) + "}";
    }

    private static String toJson(LogRecorder.Snapshot line) {
        return "{\"level\":" + ServerClient.quote(line.level())
                + ",\"time\":" + line.time()
                + ",\"logger\":" + ServerClient.quote(line.logger())
                + ",\"thread\":" + ServerClient.quote(line.thread())
                + ",\"endpoint\":" + (line.endpoint() == null ? null : ServerClient.quote(line.endpoint()))
                + ",\"message\":" + ServerClient.quote(line.message())
                + ",\"stackTrace\":" + (line.stackTrace() == null ? null : ServerClient.quote(line.stackTrace())) + "}";
    }

    private void warnOnce(String message) {
        if (!warned) {
            MonitoringAgent.log(message);
            warned = true;
        }
    }
}
