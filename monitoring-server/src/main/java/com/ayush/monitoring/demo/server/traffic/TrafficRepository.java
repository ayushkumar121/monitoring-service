package com.ayush.monitoring.demo.server.traffic;

import com.ayush.monitoring.demo.server.metrics.MetricsBatch;
import com.ayush.monitoring.demo.server.metrics.TimeRange;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Where requests come from. */
@Repository
@RequiredArgsConstructor
public class TrafficRepository {

    private static final String PERIOD = "service_id = ? AND window_start >= ? AND window_start < ?";
    private static final String UNIQUE_IPS = "COUNT(DISTINCT CASE WHEN ip NOT LIKE '(%' THEN ip END)";
    private static final String COUNTRIES = "COUNT(DISTINCT CASE WHEN country <> '' THEN country END)";

    private final JdbcTemplate jdbc;
    private final CountryLookup countries;

    /** An agent may resend a batch after a timeout, so a row that already exists is left alone. */
    @Transactional
    public void save(long serviceId, MetricsBatch batch) {
        MetricsBatch.Traffic traffic = batch.traffic();
        if (traffic == null) {
            return;
        }
        long start = traffic.windowStart();
        String instance = batch.instance();
        jdbc.batchUpdate("""
                INSERT INTO traffic_ips (service_id, window_start, instance, ip, country, requests, errors)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE id = id
                """, traffic.ips().stream().map(ip -> new Object[]{
                        serviceId, start, instance, ip.name(), countries.find(ip.name()), ip.count(), ip.errors()
                }).toList());

        // Many headers are for the same client, such as each version of Chrome.
        Map<UserAgent, long[]> clients = new LinkedHashMap<>();
        for (MetricsBatch.Source header : traffic.userAgents()) {
            long[] counts = clients.computeIfAbsent(UserAgent.parse(header.name()), client -> new long[2]);
            counts[0] += header.count();
            counts[1] += header.errors();
        }
        jdbc.batchUpdate("""
                INSERT INTO traffic_clients (service_id, window_start, instance, client, device, bot, requests, errors)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE id = id
                """, clients.entrySet().stream().map(e -> new Object[]{
                        serviceId, start, instance, e.getKey().client(), e.getKey().device(), e.getKey().bot(),
                        e.getValue()[0], e.getValue()[1]
                }).toList());

        jdbc.batchUpdate("""
                INSERT INTO traffic_referrers (service_id, window_start, instance, referrer, requests, errors)
                VALUES (?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE id = id
                """, traffic.referrers().stream().map(r -> new Object[]{
                        serviceId, start, instance, r.name(), r.count(), r.errors()
                }).toList());
    }

    /** The ones with the most requests first. */
    public List<TrafficRow> findRows(long serviceId, TrafficKind kind, TimeRange range, int limit) {
        long total = jdbc.queryForObject(
                "SELECT COALESCE(SUM(requests), 0) FROM %s WHERE %s".formatted(kind.getTable(), PERIOD),
                Long.class, serviceId, range.from(), range.to());
        boolean ips = kind == TrafficKind.IPS;
        return jdbc.query("""
                SELECT %1$s AS value, %2$s AS country, SUM(requests) AS requests, SUM(errors) AS errors
                FROM %3$s
                WHERE %4$s AND %5$s
                GROUP BY %1$s
                ORDER BY SUM(requests) DESC, %1$s
                LIMIT ?
                """.formatted(kind.getColumn(), ips ? "MAX(country)" : "NULL", kind.getTable(), PERIOD, kind.getCondition()),
                (rs, rowNum) -> {
                    String value = rs.getString("value");
                    long requests = rs.getLong("requests");
                    return new TrafficRow(kind.label(value), value,
                            rs.getString("country"),
                            requests, 100.0 * requests / total, 100.0 * rs.getLong("errors") / requests);
                }, serviceId, range.from(), range.to(), limit);
    }

    /** A single country, IP address and so on. */
    public List<TrafficPoint> findPoints(long serviceId, TrafficKind kind, String value, TimeRange range) {
        List<TrafficPoint> points = range.fill(start -> new TrafficPoint(start, 0, 0, null));
        jdbc.query("""
                SELECT (window_start - ?) DIV ? AS step, SUM(requests) AS requests, SUM(errors) AS errors
                FROM %s
                WHERE %s AND %s AND %s = ?
                GROUP BY step
                """.formatted(kind.getTable(), PERIOD, kind.getCondition(), kind.getColumn()), rs -> {
                    int step = rs.getInt("step");
                    long requests = rs.getLong("requests");
                    points.set(step, new TrafficPoint(points.get(step).startMs(), requests,
                            requests / range.minutesInStep(step), 100.0 * rs.getLong("errors") / requests));
                }, range.from(), range.stepMs(), serviceId, range.from(), range.to(), value);
        return points;
    }

    TrafficTotals findTotals(long serviceId, TimeRange range) {
        long bots = jdbc.queryForObject(
                "SELECT COALESCE(SUM(requests), 0) FROM traffic_clients WHERE bot AND " + PERIOD,
                Long.class, serviceId, range.from(), range.to());
        return jdbc.queryForObject("""
                SELECT COALESCE(SUM(requests), 0) AS requests, %s AS ips, %s AS countries
                FROM traffic_ips
                WHERE %s
                """.formatted(UNIQUE_IPS, COUNTRIES, PERIOD),
                (rs, rowNum) -> new TrafficTotals(rs.getLong("requests"), bots, rs.getLong("ips"), rs.getLong("countries")),
                serviceId, range.from(), range.to());
    }

    /** The whole service, for each step of the range. */
    List<TrafficTotals> findTotalsByStep(long serviceId, TimeRange range) {
        List<TrafficTotals> totals = new ArrayList<>(range.fill(start -> TrafficTotals.NONE));
        jdbc.query("""
                SELECT (window_start - ?) DIV ? AS step, SUM(requests) AS requests, %s AS ips, %s AS countries
                FROM traffic_ips
                WHERE %s
                GROUP BY step
                """.formatted(UNIQUE_IPS, COUNTRIES, PERIOD), rs -> {
                    totals.set(rs.getInt("step"), new TrafficTotals(
                            rs.getLong("requests"), 0, rs.getLong("ips"), rs.getLong("countries")));
                }, range.from(), range.stepMs(), serviceId, range.from(), range.to());
        jdbc.query("""
                SELECT (window_start - ?) DIV ? AS step, SUM(requests) AS bots
                FROM traffic_clients
                WHERE bot AND %s
                GROUP BY step
                """.formatted(PERIOD), rs -> {
                    TrafficTotals t = totals.get(rs.getInt("step"));
                    totals.set(rs.getInt("step"),
                            new TrafficTotals(t.requests(), rs.getLong("bots"), t.uniqueIps(), t.countries()));
                }, range.from(), range.stepMs(), serviceId, range.from(), range.to());
        return totals;
    }
}
