package com.ayush.monitoring.demo.server.logs;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.Arrays;
import java.util.List;

/** Which log lines to keep, from least to most. Each includes the ones before it. */
@Getter
@RequiredArgsConstructor
public enum LogLevel {

    OFF("Off"),
    ERROR("ERROR only"),
    WARN("WARN and above"),
    INFO("INFO and above"),
    DEBUG("DEBUG and above");

    private final String label;

    boolean includes(LogLevel line) {
        return line != OFF && line.compareTo(this) <= 0;
    }

    /** Names of the lines that this level includes. */
    List<String> lines() {
        return Arrays.stream(values()).filter(this::includes).map(Enum::name).toList();
    }
}
