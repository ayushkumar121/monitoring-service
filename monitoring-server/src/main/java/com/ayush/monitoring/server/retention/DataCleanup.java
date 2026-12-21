package com.ayush.monitoring.server.retention;

import com.ayush.monitoring.server.instances.InstanceRepository;
import com.ayush.monitoring.server.service.Retention;
import com.ayush.monitoring.server.service.ServiceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.TimeUnit;

/** Deletes data that is older than its service keeps it. */
@Slf4j
@Component
@RequiredArgsConstructor
class DataCleanup {

    private final RetentionRepository retentions;
    private final ServiceRepository services;
    private final InstanceRepository instances;

    @Scheduled(initialDelay = 1, fixedDelay = 60, timeUnit = TimeUnit.MINUTES)
    void deleteOld() {
        for (long serviceId : retentions.findServiceIds()) {
            try {
                Retention retention = services.findRetention(serviceId);
                retentions.deleteApmBefore(serviceId, daysAgo(retention.apmDays()));
                instances.deleteSeenBefore(serviceId, daysAgo(retention.apmDays()));
                retentions.deleteTrafficBefore(serviceId, daysAgo(retention.trafficDays()));
                retentions.deleteLogsBefore(serviceId, daysAgo(retention.logDays()));
            } catch (RuntimeException e) {
                log.warn("Could not delete old data of service {}. Trying again in an hour", serviceId, e);
            }
        }
    }

    private static long daysAgo(int days) {
        return Instant.now().minus(Duration.ofDays(days)).toEpochMilli();
    }
}
