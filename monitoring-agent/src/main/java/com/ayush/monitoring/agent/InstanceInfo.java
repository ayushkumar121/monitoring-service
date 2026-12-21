package com.ayush.monitoring.agent;

import java.lang.management.ManagementFactory;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Collections;

/**
 * What the dashboard's Instances tab shows about this running copy of the app.
 *
 * @param name      the {@code instance-name} argument or MONITORING_INSTANCE_NAME, otherwise the hostname
 * @param ip        the first non-loopback IPv4 address, or null if there is none
 * @param startedAt when the JVM started, in epoch milliseconds
 */
record InstanceInfo(String name, String hostname, String ip, long pid, String jvmVersion,
                    String agentVersion, long startedAt) {

    /** Called on the reporter thread, since looking up the hostname can wait on DNS for a few seconds. */
    static InstanceInfo detect(String nameOverride) {
        String hostname = limit(findHostname(), 255);
        String name = nameOverride == null || nameOverride.isBlank() ? hostname : limit(nameOverride.strip(), 255);
        String vendor = System.getProperty("java.vendor", "");
        String jvm = Runtime.version() + (vendor.isBlank() ? "" : " (" + vendor + ")");
        String version = MonitoringAgent.class.getPackage().getImplementationVersion();
        return new InstanceInfo(name, hostname, findIp(), ProcessHandle.current().pid(), limit(jvm, 100),
                limit(version == null ? "dev" : version, 50), ManagementFactory.getRuntimeMXBean().getStartTime());
    }

    String toJson() {
        return "{\"name\":" + ServerClient.quote(name)
                + ",\"hostname\":" + ServerClient.quote(hostname)
                + ",\"ip\":" + (ip == null ? "null" : ServerClient.quote(ip))
                + ",\"pid\":" + pid
                + ",\"jvmVersion\":" + ServerClient.quote(jvmVersion)
                + ",\"agentVersion\":" + ServerClient.quote(agentVersion)
                + ",\"startedAt\":" + startedAt + "}";
    }

    private static String findHostname() {
        // Set in most containers and on Windows, and needs no lookup.
        for (String variable : new String[]{"HOSTNAME", "COMPUTERNAME"}) {
            String value = System.getenv(variable);
            if (value != null && !value.isBlank()) {
                return value.strip();
            }
        }
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            return "unknown";
        }
    }

    private static String findIp() {
        try {
            for (NetworkInterface nic : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!nic.isUp() || nic.isLoopback() || nic.isVirtual()) {
                    continue;
                }
                for (InetAddress address : Collections.list(nic.getInetAddresses())) {
                    if (address instanceof Inet4Address && !address.isLoopbackAddress() && !address.isLinkLocalAddress()) {
                        return address.getHostAddress();
                    }
                }
            }
        } catch (Exception ignored) {
            // Shown as unknown on the dashboard.
        }
        return null;
    }

    private static String limit(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }
}
