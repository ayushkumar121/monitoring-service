package com.ayush.monitoring.server.instances;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * A running copy of a service, with its stats for the time range. Details are null for instances started
 * by older agents, request stats are null without requests, and JVM stats without samples.
 *
 * @param instance the id the agent picks when it starts
 * @param uptimeMs how long it has run, or null if it has stopped
 */
public record InstanceView(String instance, String name, String hostname, String ip, Long pid,
                           String jvmVersion, String agentVersion, LocalDateTime startedAt,
                           LocalDateTime firstSeen, LocalDateTime lastSeen, boolean active, Long uptimeMs,
                           long requests, double requestsPerMinute, Double avgMs, Double p95Ms, Double errorPercent,
                           Double cpuPercent, Double heapUsedMb, Double heapMaxMb, Double threads,
                           Double gcMillisPerMinute) {

    public String displayName() {
        return name != null ? name : "Instance " + instance.substring(0, 8);
    }

    /** Such as "3d 4h", "2h 15m" or "45s". */
    public String uptime() {
        if (uptimeMs == null) {
            return null;
        }
        Duration d = Duration.ofMillis(Math.max(0, uptimeMs));
        if (d.toDays() > 0) {
            return d.toDays() + "d " + d.toHoursPart() + "h";
        }
        if (d.toHours() > 0) {
            return d.toHours() + "h " + d.toMinutesPart() + "m";
        }
        return d.toMinutes() > 0 ? d.toMinutes() + "m " + d.toSecondsPart() + "s" : d.toSeconds() + "s";
    }

    /** Heap used as a share of its limit, for the bar. */
    public Double heapPercent() {
        return heapUsedMb == null || heapMaxMb == null || heapMaxMb == 0 ? null : 100 * heapUsedMb / heapMaxMb;
    }
}
