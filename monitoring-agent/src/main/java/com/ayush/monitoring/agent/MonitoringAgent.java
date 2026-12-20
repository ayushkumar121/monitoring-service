package com.ayush.monitoring.agent;

import java.lang.instrument.Instrumentation;

public class MonitoringAgent {

    public static void premain(String args, Instrumentation inst) {
        try {
            AgentConfig config = AgentConfig.parse(args, System.getenv("MONITORING_API_KEY"));
            log("loaded for app '" + config.app() + "', server " + config.server());

            ErrorMetrics.setIncludeMessages(config.errorMessages());
            TrafficMetrics.configure(config.clientIp());
            ErrorMetrics.watchThreads();
            Instrumentations.install(inst);

            ServerClient client = new ServerClient(config);
            ServiceRegistrar registrar = new ServiceRegistrar(config, client);
            MetricsReporter reporter = new MetricsReporter(config, client, registrar);
            startDaemon(registrar, "monitoring-agent-register");
            startDaemon(reporter, "monitoring-agent-metrics");
            Runtime.getRuntime().addShutdownHook(new Thread(() -> flush(reporter)));
        } catch (Throwable t) {
            log("disabled: " + t.getMessage());
        }
    }

    /** Sends the last few seconds of metrics, without holding up shutdown for more than 2 seconds. */
    private static void flush(MetricsReporter reporter) {
        try {
            startDaemon(() -> reporter.report(true), "monitoring-agent-flush").join(2_000);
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
