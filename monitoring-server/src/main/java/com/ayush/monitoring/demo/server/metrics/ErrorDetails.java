package com.ayush.monitoring.demo.server.metrics;

import java.time.LocalDateTime;

public record ErrorDetails(long id, String fingerprint, String type, String location, String message, String stackTrace,
                           LocalDateTime firstSeen, LocalDateTime lastSeen) {

    public String shortType() {
        return type.substring(type.lastIndexOf('.') + 1);
    }
}
