package com.ayush.monitoring.demo.server.logs;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * @param endpoint   null outside of requests
 * @param stackTrace null without an exception, and in lists
 */
public record LogLine(long id, long loggedAt, String level, String logger, String thread, String endpoint,
                      String message, String stackTrace) {

    public LocalDateTime time() {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(loggedAt), ZoneId.systemDefault());
    }

    /** Without the package. */
    public String shortLogger() {
        return logger.substring(logger.lastIndexOf('.') + 1);
    }

    public LogFilter.Position position() {
        return new LogFilter.Position(loggedAt, id);
    }
}
