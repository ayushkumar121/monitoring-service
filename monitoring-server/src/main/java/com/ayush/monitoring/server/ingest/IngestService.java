package com.ayush.monitoring.server.ingest;

import com.ayush.monitoring.server.apm.EndpointRepository;
import com.ayush.monitoring.server.apm.ErrorRepository;
import com.ayush.monitoring.server.apm.JvmRepository;
import com.ayush.monitoring.server.apm.QueryRepository;
import com.ayush.monitoring.server.apm.TransactionRepository;
import com.ayush.monitoring.server.instances.InstanceRepository;
import com.ayush.monitoring.server.logs.LogLevel;
import com.ayush.monitoring.server.logs.LogRepository;
import com.ayush.monitoring.server.service.ServiceRepository;
import com.ayush.monitoring.server.traffic.TrafficRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Saves what agents send. */
@Service
@RequiredArgsConstructor
class IngestService {

    private final ServiceRepository services;
    private final EndpointRepository endpoints;
    private final QueryRepository queries;
    private final ErrorRepository errors;
    private final JvmRepository jvm;
    private final TrafficRepository traffic;
    private final TransactionRepository transactions;
    private final LogRepository logs;
    private final InstanceRepository instances;

    /** Returns the log level set on the dashboard for the service. */
    LogLevel save(long namespaceId, MetricsBatch batch) {
        ServiceRepository.Ingesting service = services.findOrCreate(namespaceId, batch.service());
        long serviceId = service.id();
        // If one of these fails, the agent resends the batch and rows already saved are skipped.
        endpoints.save(serviceId, batch);
        queries.save(serviceId, batch);
        errors.save(serviceId, batch);
        jvm.save(serviceId, batch);
        traffic.save(serviceId, batch);
        transactions.save(serviceId, batch);
        logs.save(serviceId, batch, service.logLevel());
        instances.save(serviceId, batch);
        services.markSeen(serviceId);
        return service.logLevel();
    }
}
