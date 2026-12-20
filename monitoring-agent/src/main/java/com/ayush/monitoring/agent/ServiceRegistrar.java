package com.ayush.monitoring.agent;

import java.io.IOException;

/** Registers this app with the monitoring server, retrying while the server is unavailable. */
class ServiceRegistrar implements Runnable {

    enum State { PENDING, REGISTERED, REJECTED }

    private static final long FIRST_RETRY_MS = 1_000;
    private static final long MAX_RETRY_MS = 60_000;

    private final AgentConfig config;
    private final ServerClient client;
    private volatile State state = State.PENDING;

    ServiceRegistrar(AgentConfig config, ServerClient client) {
        this.config = config;
        this.client = client;
    }

    State state() {
        return state;
    }

    @Override
    public void run() {
        String body = "{\"name\":" + ServerClient.quote(config.app()) + "}";
        long delay = FIRST_RETRY_MS;
        boolean warned = false;

        while (true) {
            String problem;
            try {
                int status = client.post("/api/services/register", body);
                if (ServerClient.isSuccess(status)) {
                    state = State.REGISTERED;
                    MonitoringAgent.log("registered '" + config.app() + "'");
                    return;
                }
                if (!ServerClient.isRetryable(status)) {
                    state = State.REJECTED;
                    MonitoringAgent.log("registration rejected, HTTP " + status
                            + (status == 401 ? " (check the API key)" : ""));
                    return;
                }
                problem = "HTTP " + status;
            } catch (IOException e) {
                problem = e.toString();
            } catch (RuntimeException e) {
                state = State.REJECTED;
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
}
