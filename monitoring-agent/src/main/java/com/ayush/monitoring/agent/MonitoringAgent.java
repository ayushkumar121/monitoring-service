package com.ayush.monitoring.agent;

import java.lang.instrument.Instrumentation;

public class MonitoringAgent {

    public static void premain(String args, Instrumentation inst) {
        try {
            AgentConfig config = AgentConfig.parse(args, System.getenv("MONITORING_API_KEY"));
            log("loaded for app '" + config.app() + "', server " + config.server());

            Thread thread = new Thread(new ServiceRegistrar(config), "monitoring-agent-register");
            thread.setDaemon(true);
            thread.start();
        } catch (Throwable t) {
            log("disabled: " + t.getMessage());
        }
    }

    static void log(String message) {
        System.err.println("[monitoring-agent] " + message);
    }
}
