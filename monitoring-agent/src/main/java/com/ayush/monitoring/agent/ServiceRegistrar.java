package com.ayush.monitoring.agent;

import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;

/** Registers this app with the monitoring server, retrying while the server is unavailable. */
class ServiceRegistrar implements Runnable {

    private static final long FIRST_RETRY_MS = 1_000;
    private static final long MAX_RETRY_MS = 60_000;
    private static final int TIMEOUT_MS = 5_000;

    private final AgentConfig config;

    ServiceRegistrar(AgentConfig config) {
        this.config = config;
    }

    @Override
    public void run() {
        long delay = FIRST_RETRY_MS;
        boolean warned = false;

        while (true) {
            String problem;
            try {
                int status = register();
                if (status >= 200 && status < 300) {
                    MonitoringAgent.log("registered '" + config.app() + "'");
                    return;
                }
                if (status < 500 && status != 408 && status != 429) {
                    // Wrong key or bad request: retrying will not help.
                    MonitoringAgent.log("registration rejected, HTTP " + status
                            + (status == 401 ? " (check the API key)" : ""));
                    return;
                }
                problem = "HTTP " + status;
            } catch (IOException e) {
                problem = e.toString();
            } catch (RuntimeException e) {
                MonitoringAgent.log("registration failed: " + e.getMessage());
                return;
            }

            if (!warned) {
                MonitoringAgent.log("server not available, will keep retrying: " + problem);
                warned = true;
            }
            try {
                Thread.sleep(delay);
            } catch (InterruptedException e) {
                return;
            }
            delay = Math.min(delay * 2, MAX_RETRY_MS);
        }
    }

    private int register() throws IOException {
        byte[] body = ("{\"name\":\"" + escape(config.app()) + "\"}").getBytes(StandardCharsets.UTF_8);

        HttpURLConnection connection = (HttpURLConnection)
                URI.create(config.server() + "/api/services/register").toURL().openConnection();
        try {
            connection.setRequestMethod("POST");
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(TIMEOUT_MS);
            connection.setReadTimeout(TIMEOUT_MS);
            connection.setRequestProperty("Content-Type", "application/json");
            connection.setRequestProperty("X-API-Key", config.key());
            connection.setDoOutput(true);
            try (OutputStream out = connection.getOutputStream()) {
                out.write(body);
            }
            return connection.getResponseCode();
        } finally {
            connection.disconnect();
        }
    }

    private static String escape(String value) {
        StringBuilder sb = new StringBuilder();
        for (char c : value.toCharArray()) {
            if (c == '"' || c == '\\') {
                sb.append('\\').append(c);
            } else if (c < 0x20) {
                sb.append(String.format("\\u%04x", (int) c));
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
