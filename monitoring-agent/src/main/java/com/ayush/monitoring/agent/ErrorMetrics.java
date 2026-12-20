package com.ayush.monitoring.agent;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/**
 * Exceptions that the app didn't handle, grouped by type, place and stack trace.
 * Public because code inlined into Spring calls it.
 */
public final class ErrorMetrics {

    /** Different errors kept per batch. The rest are only counted, so a flood of errors stays cheap. */
    private static final int MAX_GROUPS = 50;
    private static final int MAX_TYPE_LENGTH = 255;
    private static final int MAX_LOCATION_LENGTH = 300;
    private static final int MAX_MESSAGE_LENGTH = 1_000;

    private static final Map<String, Group> GROUPS = new HashMap<>();
    private static volatile boolean enabled = true;
    private static volatile boolean includeMessages = true;

    private ErrorMetrics() {}

    /** @param message null if there is none, or if messages are turned off */
    record Snapshot(String fingerprint, String type, String location, String message, String stackTrace,
                    long count, long lastSeen) {}

    /** An exception that left a controller without any handler for it. */
    public static void recordRequest(String method, Object route, Throwable error) {
        record(error, method + " " + RequestMetrics.path(route));
    }

    /** An exception in a scheduled or async method that reached Spring's default handler. */
    public static void recordBackground(String handlerType, Throwable error) {
        record(error, handlerType.contains("Async") ? "Async method" : "Scheduled method");
    }

    /** Also records exceptions that end a thread. They're still printed, or passed to the app's own handler. */
    static void watchThreads() {
        Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                // Numbered names, such as pool-1-thread-7, are the same place.
                record(error, "Thread " + thread.getName().replaceAll("\\d+", "N"));
            } catch (Throwable t) {
                // Never hide the app's own error.
            }
            if (previous != null) {
                previous.uncaughtException(thread, error);
            } else {
                System.err.print("Exception in thread \"" + thread.getName() + "\" ");
                error.printStackTrace();
            }
        });
    }

    static void setIncludeMessages(boolean include) {
        includeMessages = include;
    }

    static void disable() {
        enabled = false;
    }

    private static void record(Throwable error, String location) {
        if (!enabled) {
            return;
        }
        Throwable cause = unwrap(error);
        String type = shorten(cause.getClass().getName(), MAX_TYPE_LENGTH);
        String place = shorten(location, MAX_LOCATION_LENGTH);
        String fingerprint = sha256(type + "\n" + place + "\n" + StackTraces.shape(cause));

        synchronized (GROUPS) {
            Group group = GROUPS.get(fingerprint);
            if (group == null) {
                if (GROUPS.size() >= MAX_GROUPS) {
                    group = GROUPS.computeIfAbsent(sha256("(other)"),
                            key -> new Group("(other errors)", "(various)", null, ""));
                } else {
                    group = new Group(type, place,
                            includeMessages ? shorten(StackTraces.message(cause), MAX_MESSAGE_LENGTH) : null,
                            StackTraces.format(cause, includeMessages));
                    GROUPS.put(fingerprint, group);
                }
            }
            group.count++;
            group.lastSeen = System.currentTimeMillis();
        }
    }

    static List<Snapshot> drain() {
        synchronized (GROUPS) {
            List<Snapshot> snapshots = new ArrayList<>();
            GROUPS.forEach((fingerprint, g) -> snapshots.add(new Snapshot(
                    fingerprint, g.type, g.location, g.message, g.stackTrace, g.count, g.lastSeen)));
            GROUPS.clear();
            return snapshots;
        }
    }

    /** Spring wraps an Error, such as a StackOverflowError, in a ServletException. */
    private static Throwable unwrap(Throwable error) {
        boolean wrapper = error.getClass().getName().equals("jakarta.servlet.ServletException");
        return wrapper && error.getCause() != null ? error.getCause() : error;
    }

    private static String shorten(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }

    private static String sha256(String value) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final class Group {
        private final String type;
        private final String location;
        private final String message;
        private final String stackTrace;
        private long count;
        private long lastSeen;

        private Group(String type, String location, String message, String stackTrace) {
            this.type = type;
            this.location = location;
            this.message = message;
            this.stackTrace = stackTrace;
        }
    }
}
