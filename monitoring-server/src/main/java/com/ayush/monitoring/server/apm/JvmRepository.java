package com.ayush.monitoring.server.apm;

import com.ayush.monitoring.server.ingest.MetricsBatch;
import com.ayush.monitoring.server.web.TimeRange;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;

/** Memory, CPU, threads and garbage collection. */
@Repository
@RequiredArgsConstructor
public class JvmRepository {

    private static final double MB = 1024 * 1024;

    /** GC time is a total, so it's divided by the number of samples, each covering 10 seconds. */
    private static final String POINTS = """
            SELECT (window_start - ?) DIV ? AS step,
                   AVG(cpu_percent) AS cpu_percent,
                   AVG(heap_used) AS heap_used,
                   AVG(heap_max) AS heap_max,
                   AVG(non_heap_used) AS non_heap_used,
                   AVG(threads) AS threads,
                   AVG(gc_millis) * 6 AS gc_millis_per_minute
            FROM jvm_metrics
            WHERE service_id = ? AND window_start >= ? AND window_start < ? %s
            GROUP BY step
            """;

    private final JdbcTemplate jdbc;

    public void save(long serviceId, MetricsBatch batch) {
        MetricsBatch.Jvm jvm = batch.jvm();
        if (jvm == null) {
            return;
        }
        // An agent may resend a batch after a timeout, so a row that already exists is left alone.
        jdbc.update("""
                INSERT INTO jvm_metrics
                    (service_id, window_start, instance, heap_used, heap_max, non_heap_used,
                     threads, gc_count, gc_millis, cpu_percent)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE id = id
                """, serviceId, batch.windowStart(), batch.instance(), jvm.heapUsed(), jvm.heapMax(),
                jvm.nonHeapUsed(), jvm.threads(), jvm.gcCount(), jvm.gcMillis(), jvm.cpuPercent());
    }

    /** Averaged over all instances. */
    public List<JvmPoint> findPoints(long serviceId, TimeRange range) {
        return queryPoints(POINTS.formatted(""), range, serviceId, range.from(), range.to());
    }

    /** For one running copy of the service. */
    public List<JvmPoint> findPoints(long serviceId, String instance, TimeRange range) {
        return queryPoints(POINTS.formatted("AND instance = ?"), range, serviceId, range.from(), range.to(), instance);
    }

    private List<JvmPoint> queryPoints(String sql, TimeRange range, Object... filter) {
        List<JvmPoint> points = range.fill(JvmPoint::empty);
        Object[] args = new Object[filter.length + 2];
        args[0] = range.from();
        args[1] = range.stepMs();
        System.arraycopy(filter, 0, args, 2, filter.length);
        jdbc.query(sql, rs -> {
            int step = rs.getInt("step");
            double cpu = rs.getDouble("cpu_percent");
            points.set(step, new JvmPoint(
                    points.get(step).startMs(),
                    rs.wasNull() ? null : cpu,
                    rs.getDouble("heap_used") / MB,
                    rs.getDouble("heap_max") / MB,
                    rs.getDouble("non_heap_used") / MB,
                    rs.getDouble("threads"),
                    rs.getDouble("gc_millis_per_minute")));
        }, args);
        return points;
    }
}
