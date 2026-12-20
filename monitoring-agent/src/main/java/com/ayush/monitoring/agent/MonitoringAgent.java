package com.ayush.monitoring.agent;

import java.lang.instrument.Instrumentation;

public class MonitoringAgent {
    public static void premain(String args, Instrumentation inst) {
        System.out.println("Monitoring agent loaded, args=" + args);
    }
}
