package com.ayush.monitoring.server.instances;

import com.ayush.monitoring.server.apm.LatencyBuckets;
import com.ayush.monitoring.server.ingest.MetricsBatch;
import com.ayush.monitoring.server.support.Times;
import com.ayush.monitoring.server.web.TimeRange;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/** The running copies of each service, with their request and JVM stats. */
@Repository
@RequiredArgsConstructor
public class InstanceRepository {

    /** Agents send metrics every 10 seconds, so after a minute without any the instance has stopped. */
    static final long ACTIVE_MS = 60_000;

    private static final double MB = 1024 * 1024;

    /** Keeps details that older agents and log batches don't send. */
    private static final String UPSERT = """
            INSERT INTO service_instances
                (service_id, instance, name, hostname, ip, pid, jvm_version, agent_version, started_at,
                 first_seen, last_seen)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) AS new
            ON DUPLICATE KEY UPDATE
                name = COALESCE(new.name, service_instances.name),
                hostname = COALESCE(new.hostname, service_instances.hostname),
                ip = COALESCE(new.ip, service_instances.ip),
                pid = COALESCE(new.pid, service_instances.pid),
                jvm_version = COALESCE(new.jvm_version, service_instances.jvm_version),
                agent_version = COALESCE(new.agent_version, service_instances.agent_version),
                started_at = COALESCE(new.started_at, service_instances.started_at),
                last_seen = GREATEST(service_instances.last_seen, new.last_seen)
            """;

    /** Requests only, as on the APM page, since scheduled and async methods would skew the numbers. */
    private static final String INSTANCES = """
            SELECT i.*, e.requests, e.errors, e.total_micros, e.max_micros, %s,
                   j.cpu_percent, j.heap_used, j.heap_max, j.threads, j.gc_millis_per_minute
            FROM service_instances i
            LEFT JOIN (
                SELECT instance, SUM(requests) AS requests,
                       SUM(CASE WHEN status >= 500 THEN requests ELSE 0 END) AS errors,
                       SUM(total_micros) AS total_micros, MAX(max_micros) AS max_micros, %s
                FROM endpoint_metrics
                WHERE service_id = ? AND window_start >= ? AND window_start < ? AND method <> 'JOB'
                GROUP BY instance
            ) e ON e.instance = i.instance
            LEFT JOIN (
                SELECT instance, AVG(cpu_percent) AS cpu_percent, AVG(heap_used) AS heap_used,
                       MAX(heap_max) AS heap_max, AVG(threads) AS threads, AVG(gc_millis) * 6 AS gc_millis_per_minute
                FROM jvm_metrics
                WHERE service_id = ? AND window_start >= ? AND window_start < ?
                GROUP BY instance
            ) j ON j.instance = i.instance
            WHERE i.service_id = ? AND i.last_seen >= ? AND i.first_seen < ?
            """.formatted(bucketColumns("e."), LatencyBuckets.SUMS);

    private final JdbcTemplate jdbc;

    /** Log batches arrive every second and say nothing new, so only metrics batches are saved. */
    public void save(long serviceId, MetricsBatch batch) {
        if (batch.jvm() == null && batch.instanceInfo() == null) {
            return;
        }
        MetricsBatch.InstanceInfo info = batch.instanceInfo();
        long now = System.currentTimeMillis();
        jdbc.update(UPSERT, serviceId, batch.instance(),
                info == null ? null : info.name(),
                info == null ? null : info.hostname(),
                info == null ? null : info.ip(),
                info == null ? null : info.pid(),
                info == null ? null : info.jvmVersion(),
                info == null ? null : info.agentVersion(),
                info == null ? null : info.startedAt(),
                now, now);
    }

    /** Instances that ran during the range, running ones first. */
    public List<InstanceView> findAll(long serviceId, TimeRange range) {
        long now = System.currentTimeMillis();
        return jdbc.query(INSTANCES + " ORDER BY i.last_seen >= ? DESC, i.name, i.first_seen",
                (rs, rowNum) -> map(rs, range, now),
                serviceId, range.from(), range.to(),
                serviceId, range.from(), range.to(),
                serviceId, range.from(), range.to(),
                now - ACTIVE_MS);
    }

    public Optional<InstanceView> find(long serviceId, String instance, TimeRange range) {
        long now = System.currentTimeMillis();
        return jdbc.query(INSTANCES + " AND i.instance = ?",
                (rs, rowNum) -> map(rs, range, now),
                serviceId, range.from(), range.to(),
                serviceId, range.from(), range.to(),
                serviceId, Long.MIN_VALUE, Long.MAX_VALUE,
                instance).stream().findFirst();
    }

    /** Instances not seen since before the service's APM retention. */
    public void deleteSeenBefore(long serviceId, long epochMs) {
        jdbc.update("DELETE FROM service_instances WHERE service_id = ? AND last_seen < ?", serviceId, epochMs);
    }

    private static InstanceView map(ResultSet rs, TimeRange range, long now) throws SQLException {
        long requests = rs.getLong("requests");
        long lastSeen = rs.getLong("last_seen");
        long startedAt = rs.getLong("started_at");
        boolean hasStart = !rs.wasNull();
        double cpu = rs.getDouble("cpu_percent");
        boolean hasCpu = !rs.wasNull();
        double heapUsed = rs.getDouble("heap_used");
        boolean hasJvm = !rs.wasNull();
        long pid = rs.getLong("pid");
        boolean hasPid = !rs.wasNull();
        return new InstanceView(
                rs.getString("instance"),
                rs.getString("name"),
                rs.getString("hostname"),
                rs.getString("ip"),
                hasPid ? pid : null,
                rs.getString("jvm_version"),
                rs.getString("agent_version"),
                hasStart ? Times.toLocal(startedAt) : null,
                Times.toLocal(rs.getLong("first_seen")),
                Times.toLocal(lastSeen),
                lastSeen >= now - ACTIVE_MS,
                hasStart && lastSeen >= now - ACTIVE_MS ? now - startedAt : null,
                requests,
                requests / range.totalMinutes(),
                requests == 0 ? null : rs.getLong("total_micros") / 1_000.0 / requests,
                requests == 0 ? null : LatencyBuckets.p95Ms(rs),
                requests == 0 ? null : 100.0 * rs.getLong("errors") / requests,
                hasCpu ? cpu : null,
                hasJvm ? heapUsed / MB : null,
                hasJvm ? rs.getDouble("heap_max") / MB : null,
                hasJvm ? rs.getDouble("threads") : null,
                hasJvm ? rs.getDouble("gc_millis_per_minute") : null);
    }

    private static String bucketColumns(String prefix) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < LatencyBuckets.COUNT; i++) {
            sb.append(i == 0 ? "" : ", ").append(prefix).append("bucket_").append(i);
        }
        return sb.toString();
    }
}
