package com.ayush.monitoring.agent;

import java.util.HashMap;
import java.util.Map;

/**
 * Agent arguments, e.g. {@code server=http://localhost:8080,app=demo}.
 *
 * @param errorMessages whether to send exception messages, which may contain customer data.
 *                      Turn off with {@code error-messages=false}
 */
record AgentConfig(String server, String app, String key, boolean errorMessages) {

    static AgentConfig parse(String args, String envKey) {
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
                !"false".equalsIgnoreCase(values.get("error-messages")));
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
