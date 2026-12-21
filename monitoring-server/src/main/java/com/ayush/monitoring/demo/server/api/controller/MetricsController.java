package com.ayush.monitoring.demo.server.api.controller;

import com.ayush.monitoring.demo.server.logs.LogLevel;
import com.ayush.monitoring.demo.server.logs.LogRepository;
import com.ayush.monitoring.demo.server.metrics.ErrorRepository;
import com.ayush.monitoring.demo.server.metrics.JvmMetricsRepository;
import com.ayush.monitoring.demo.server.metrics.MetricsBatch;
import com.ayush.monitoring.demo.server.metrics.MetricsRepository;
import com.ayush.monitoring.demo.server.metrics.QueryMetricsRepository;
import com.ayush.monitoring.demo.server.metrics.TransactionRepository;
import com.ayush.monitoring.demo.server.traffic.TrafficRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/metrics")
@RequiredArgsConstructor
public class MetricsController {

    private final JdbcClient jdbc;
    private final MetricsRepository metrics;
    private final QueryMetricsRepository queryMetrics;
    private final ErrorRepository errors;
    private final JvmMetricsRepository jvmMetrics;
    private final TrafficRepository traffic;
    private final LogRepository logs;
    private final TransactionRepository transactions;

    private record Service(long id, LogLevel logLevel) {}

    /** Answers with the log level set on the dashboard, so that agents follow it without a restart. */
    @PostMapping
    public ResponseEntity<Void> save(@AuthenticationPrincipal Long namespaceId, @RequestBody MetricsBatch batch) {
        if (!batch.isValid()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid metrics");
        }

        Service service = findService(namespaceId, batch.service());
        if (service == null) {
            // A new service is added by its first batch.
            jdbc.sql("INSERT INTO services (namespace_id, name) VALUES (?, ?) ON DUPLICATE KEY UPDATE id = id")
                    .param(namespaceId)
                    .param(batch.service())
                    .update();
            service = findService(namespaceId, batch.service());
        }

        long serviceId = service.id();
        // If one of these fails, the agent resends the batch and rows already saved are skipped.
        metrics.save(serviceId, batch);
        queryMetrics.save(serviceId, batch);
        errors.save(serviceId, batch);
        jvmMetrics.save(serviceId, batch);
        traffic.save(serviceId, batch);
        transactions.save(serviceId, batch);
        logs.save(serviceId, batch, service.logLevel());
        // At most every 15 seconds, since logs alone arrive every second.
        jdbc.sql("""
                UPDATE services SET last_seen_at = CURRENT_TIMESTAMP
                WHERE id = ? AND (last_seen_at IS NULL OR last_seen_at < CURRENT_TIMESTAMP - INTERVAL 15 SECOND)
                """)
                .param(serviceId)
                .update();
        return ResponseEntity.noContent().header("X-Log-Level", service.logLevel().name()).build();
    }

    /** Null if the namespace has no service with that name yet. */
    private Service findService(long namespaceId, String name) {
        return jdbc.sql("SELECT id, log_level FROM services WHERE namespace_id = ? AND name = ?")
                .param(namespaceId)
                .param(name)
                .query((rs, rowNum) -> new Service(rs.getLong("id"), LogLevel.valueOf(rs.getString("log_level"))))
                .optional()
                .orElse(null);
    }
}
