package com.ayush.monitoring.agent;

import java.lang.instrument.Instrumentation;
import java.util.UUID;

public class MonitoringAgent {

    public static void premain(String args, Instrumentation inst) {
        try {
            AgentConfig config = AgentConfig.parse(args, System.getenv("MONITORING_API_KEY"));
            log("loaded for app '" + config.app() + "', server " + config.server());

            TrafficMetrics.configure(config.clientIp());
            ErrorMetrics.watchThreads();
            Instrumentations.install(inst);

            ServerClient client = new ServerClient(config);
            ServiceRegistrar registrar = new ServiceRegistrar(config, client);
            String instance = UUID.randomUUID().toString();
            MetricsReporter metrics = new MetricsReporter(config, client, registrar, instance);
            LogReporter logs = new LogReporter(config, client, registrar, instance);
            startDaemon(registrar, "monitoring-agent-register");
            startDaemon(metrics, "monitoring-agent-metrics");
            startDaemon(logs, "monitoring-agent-logs");
            Runtime.getRuntime().addShutdownHook(new Thread(() -> flush(metrics, logs)));
        } catch (Throwable t) {
            log("disabled: " + t.getMessage());
        }
    }

    /** Sends the last few seconds of metrics and logs, without holding up shutdown for more than 2 seconds. */
    private static void flush(MetricsReporter metrics, LogReporter logs) {
        try {
            startDaemon(() -> {
                metrics.report(true);
                logs.report();
            }, "monitoring-agent-flush").join(2_000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static Thread startDaemon(Runnable task, String name) {
        Thread thread = new Thread(task, name);
        thread.setDaemon(true);
        thread.start();
        return thread;
    }

    static void log(String message) {
        System.err.println("[monitoring-agent] " + message);
    }
}
