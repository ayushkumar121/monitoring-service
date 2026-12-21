package com.ayush.monitoring.agent;

import java.util.HashMap;
import java.util.Map;

/**
 * Agent arguments, e.g. {@code server=http://localhost:8080,app=demo}.
 *
 * @param clientIp how to find client addresses. Set with {@code trusted-proxies=203.0.113.7;198.51.100.0/24}
 *                 and {@code ip-addresses=shortened}
 * @param instanceName what the dashboard calls this copy of the app, or null for its hostname. Set with
 *                     {@code instance-name=orders-1} or MONITORING_INSTANCE_NAME
 */
record AgentConfig(String server, String app, String key, ClientIp clientIp, String instanceName) {

    static AgentConfig parse(String args, String envKey, String envInstanceName) {
        Map<String, String> values = new HashMap<>();
        for (String pair : (args == null ? "" : args).split(",")) {
            int eq = pair.indexOf('=');
            if (eq > 0) {
                values.put(pair.substring(0, eq).strip(), pair.substring(eq + 1).strip());
            }
        }

        String server = required(values.get("server"), "missing 'server' argument");
        String app = required(values.get("app"), "missing 'app' argument");
        String key = required(values.getOrDefault("key", envKey),
                "missing API key, set MONITORING_API_KEY or the 'key' argument");

        return new AgentConfig(server.replaceAll("/+$", ""), app, key,
                new ClientIp(values.get("trusted-proxies"), "shortened".equalsIgnoreCase(values.get("ip-addresses"))),
                values.getOrDefault("instance-name", envInstanceName));
    }

    private static String required(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(message);
        }
        return value;
    }

    /** Keeps the key out of logs. */
    @Override
    public String toString() {
        return "AgentConfig[server=" + server + ", app=" + app + "]";
    }
}
