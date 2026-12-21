package com.ayush.monitoring.agent;

import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;

/**
 * Sends JSON to the monitoring server. The server adds the service on its first batch, so there is no
 * separate registration.
 */
class ServerClient {

    private static final int TIMEOUT_MS = 5_000;

    private final AgentConfig config;
    private volatile boolean connected;
    private volatile boolean rejected;

    ServerClient(AgentConfig config) {
        this.config = config;
    }

    /** True once the server has refused the API key. Nothing more is sent after that. */
    boolean isRejected() {
        return rejected;
    }

    /** Returns the HTTP status. The server also answers with the log level set on the dashboard. */
    int post(String path, String json) throws IOException {
        HttpURLConnection connection = (HttpURLConnection)
                URI.create(config.server() + path).toURL().openConnection();
        try {
            connection.setRequestMethod("POST");
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(TIMEOUT_MS);
            connection.setReadTimeout(TIMEOUT_MS);
            connection.setRequestProperty("Content-Type", "application/json");
            connection.setRequestProperty("X-API-Key", config.key());
            connection.setDoOutput(true);
            try (OutputStream out = connection.getOutputStream()) {
                out.write(json.getBytes(StandardCharsets.UTF_8));
            }
            int status = connection.getResponseCode();
            String logLevel = connection.getHeaderField("X-Log-Level");
            if (isSuccess(status)) {
                if (logLevel != null) {
                    LogRecorder.setLevel(logLevel);
                }
                if (!connected) {
                    connected = true;
                    MonitoringAgent.log("sending data for '" + config.app() + "'");
                }
            } else if ((status == 401 || status == 403) && !rejected) {
                rejected = true;
                MonitoringAgent.log("stopped, the server refused the API key (HTTP " + status + ")");
            }
            return status;
        } finally {
            connection.disconnect();
        }
    }

    static boolean isSuccess(int status) {
        return status >= 200 && status < 300;
    }

    /** False for a wrong key or bad request, where retrying will not help. */
    static boolean isRetryable(int status) {
        return status >= 500 || status == 408 || status == 429;
    }

    static String quote(String value) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : value.toCharArray()) {
            if (c == '"' || c == '\\') {
                sb.append('\\').append(c);
            } else if (c < 0x20) {
                sb.append(String.format("\\u%04x", (int) c));
            } else {
                sb.append(c);
            }
        }
        return sb.append('"').toString();
    }
}
