package com.ayush.monitoring.server.ingest;

import com.ayush.monitoring.server.logs.LogLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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

    private final IngestService ingest;

    /** Answers with the log level set on the dashboard, so that agents follow it without a restart. */
    @PostMapping
    public ResponseEntity<Void> save(@AuthenticationPrincipal Long namespaceId, @RequestBody MetricsBatch batch) {
        if (!batch.isValid()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid metrics");
        }
        LogLevel logLevel = ingest.save(namespaceId, batch);
        return ResponseEntity.noContent().header("X-Log-Level", logLevel.name()).build();
    }
}
