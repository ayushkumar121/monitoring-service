package com.ayush.monitoring.demo.server.api.controller;

import com.ayush.monitoring.demo.server.metrics.ErrorRepository;
import com.ayush.monitoring.demo.server.metrics.JvmMetricsRepository;
import com.ayush.monitoring.demo.server.metrics.MetricsBatch;
import com.ayush.monitoring.demo.server.metrics.MetricsRepository;
import com.ayush.monitoring.demo.server.metrics.QueryMetricsRepository;
import com.ayush.monitoring.demo.server.traffic.TrafficRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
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

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void save(@AuthenticationPrincipal Long namespaceId, @RequestBody MetricsBatch batch) {
        if (!batch.isValid()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid metrics");
        }

        long serviceId = jdbc.sql("SELECT id FROM services WHERE namespace_id = ? AND name = ?")
                .param(namespaceId)
                .param(batch.service())
                .query(Long.class)
                .optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "service not registered"));

        // If one of these fails, the agent resends the batch and rows already saved are skipped.
        metrics.save(serviceId, batch);
        queryMetrics.save(serviceId, batch);
        errors.save(serviceId, batch);
        jvmMetrics.save(serviceId, batch);
        traffic.save(serviceId, batch);
    }
}
