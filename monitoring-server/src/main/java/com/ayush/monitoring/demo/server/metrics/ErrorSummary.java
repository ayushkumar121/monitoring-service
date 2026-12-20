package com.ayush.monitoring.demo.server.metrics;

import java.time.LocalDateTime;

/** One row of the errors table on the service details page. */
public record ErrorSummary(long id, String type, String location, String message,
                           long occurrences, LocalDateTime lastSeen) {

    public String shortType() {
        return type.substring(type.lastIndexOf('.') + 1);
    }
}
