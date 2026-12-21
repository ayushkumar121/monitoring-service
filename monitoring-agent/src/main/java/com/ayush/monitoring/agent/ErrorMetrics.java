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

    private ErrorMetrics() {}

    /** @param message null if there is none */
    record Snapshot(String fingerprint, String type, String location, String message, String stackTrace,
                    long count, long lastSeen) {}

    /** An exception that left a controller without any handler for it. Returns its fingerprint. */
    public static String recordRequest(String method, Object route, Throwable error) {
        return record(error, method + " " + RequestMetrics.path(route));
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

    static void disable() {
        enabled = false;
    }

    /** How an error is grouped, without counting it. Transactions use it to link to their error. */
    static String fingerprint(Throwable error, String location) {
        Throwable cause = unwrap(error);
        return sha256(typeOf(cause) + "\n" + shorten(location, MAX_LOCATION_LENGTH) + "\n" + StackTraces.shape(cause));
    }

    static String typeOf(Throwable error) {
        return shorten(unwrap(error).getClass().getName(), MAX_TYPE_LENGTH);
    }

    /** Null if there is none. */
    static String messageOf(Throwable error) {
        return shorten(StackTraces.message(unwrap(error)), MAX_MESSAGE_LENGTH);
    }

    /** Returns the fingerprint, or null when disabled. */
    private static String record(Throwable error, String location) {
        if (!enabled) {
            return null;
        }
        Throwable cause = unwrap(error);
        String type = typeOf(cause);
        String place = shorten(location, MAX_LOCATION_LENGTH);
        String fingerprint = fingerprint(cause, location);

        synchronized (GROUPS) {
            Group group = GROUPS.get(fingerprint);
            if (group == null) {
                if (GROUPS.size() >= MAX_GROUPS) {
                    group = GROUPS.computeIfAbsent(sha256("(other)"),
                            key -> new Group("(other errors)", "(various)", null, ""));
                } else {
                    group = new Group(type, place,
                            shorten(StackTraces.message(cause), MAX_MESSAGE_LENGTH),
                            StackTraces.format(cause));
                    GROUPS.put(fingerprint, group);
                }
            }
            group.count++;
            group.lastSeen = System.currentTimeMillis();
        }
        return fingerprint;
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
