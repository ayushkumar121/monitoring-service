package com.ayush.monitoring.agent;

import java.net.URI;
import java.util.Enumeration;
import java.util.Locale;
import java.util.Map;

/** Where requests come from. Public because code inlined into DispatcherServlet calls it. */
public final class TrafficMetrics {

    private static final int MAX_USER_AGENT_LENGTH = 300;
    private static final int MAX_HOST_LENGTH = 255;
    private static final String OTHER = "(other)";

    private static final LatencyRegistry<String> IPS = new LatencyRegistry<>(2_000);
    private static final LatencyRegistry<String> USER_AGENTS = new LatencyRegistry<>(500);
    private static final LatencyRegistry<String> REFERRERS = new LatencyRegistry<>(500);

    private static volatile ClientIp clientIp = new ClientIp(null, false);

    private TrafficMetrics() {}

    record Snapshot(Map<String, LatencyRegistry.Snapshot> ips,
                    Map<String, LatencyRegistry.Snapshot> userAgents,
                    Map<String, LatencyRegistry.Snapshot> referrers) {

        boolean isEmpty() {
            return ips.isEmpty();
        }
    }

    static void configure(ClientIp clientIp) {
        TrafficMetrics.clientIp = clientIp;
    }

    public static void record(String remoteAddress, Enumeration<String> forwardedFor, String userAgent,
                              String referrer, String serverName, int status) {
        boolean error = status >= 400;
        IPS.add(clientIp.find(remoteAddress, forwardedFor), OTHER, 0, error);
        USER_AGENTS.add(shorten(userAgent), OTHER, 0, error);
        REFERRERS.add(host(referrer, serverName), OTHER, 0, error);
    }

    static Snapshot drain() {
        return new Snapshot(IPS.drain(), USER_AGENTS.drain(), REFERRERS.drain());
    }

    private static String shorten(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) {
            return "";
        }
        return userAgent.length() > MAX_USER_AGENT_LENGTH ? userAgent.substring(0, MAX_USER_AGENT_LENGTH) : userAgent;
    }

    /** Only the domain, since the rest of the address can contain personal data. Empty if there is none. */
    private static String host(String referrer, String serverName) {
        if (referrer == null || referrer.isBlank()) {
            return "";
        }
        try {
            String host = URI.create(referrer.strip()).getHost();
            if (host == null || host.length() > MAX_HOST_LENGTH) {
                return "";
            }
            host = host.toLowerCase(Locale.ROOT);
            if (host.equalsIgnoreCase(serverName)) {
                return "(same site)";
            }
            return host.startsWith("www.") ? host.substring(4) : host;
        } catch (IllegalArgumentException e) {
            return "";
        }
    }
}
