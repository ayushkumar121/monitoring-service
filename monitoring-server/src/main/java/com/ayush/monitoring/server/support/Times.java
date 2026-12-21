package com.ayush.monitoring.server.support;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

public final class Times {

    private Times() {}

    /** Agents send times as epoch milliseconds. */
    public static LocalDateTime toLocal(long epochMs) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMs), ZoneId.systemDefault());
    }
}
