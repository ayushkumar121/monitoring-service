package com.ayush.monitoring.agent;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * Log lines of the app, at the level that the server asks for. Public because code inlined into
 * Logback, Log4j and Spring calls it.
 */
public final class LogRecorder {

    /** From least to most. Anything below DEBUG is never collected. */
    private static final List<String> LEVELS = List.of("OFF", "ERROR", "WARN", "INFO", "DEBUG");
    private static final int OFF = 0;
    private static final int ERROR = 1;
    private static final int WARN = 2;

    /** Lines kept per batch, separately so that a flood of other lines can't push out the errors. */
    private static final int MAX_ERRORS = 500;
    private static final int MAX_OTHERS = 500;

    /** Text sent per batch, since up to 30 batches wait in memory while the server is down. */
    private static final int MAX_BATCH_LENGTH = 1_000_000;
    private static final int MAX_NAME_LENGTH = 255;
    private static final int MAX_MESSAGE_LENGTH = 4_000;

    private static final ThreadLocal<Request> REQUEST = new ThreadLocal<>();
    private static final ThreadLocal<Failure> FAILURE = new ThreadLocal<>();

    /** Until the server says otherwise. */
    private static volatile int level = WARN;

    private static List<Line> errors = new ArrayList<>();
    private static List<Line> others = new ArrayList<>();
    private static long lines;
    private static long dropped;
    private static int droppedLevel = LEVELS.size();

    private LogRecorder() {}

    /** The request that a thread is handling. Its endpoint is only known once it has been matched. */
    private static final class Request {
        private volatile String endpoint;
        private int depth;
    }

    /** An exception that ended a request. Tomcat logs it after the request has left Spring. */
    private record Failure(WeakReference<Throwable> error, Request request) {}

    /** @param order when it was logged, since several lines can share a millisecond */
    private record Line(long order, int level, long time, String logger, String thread, Request request,
                        String message, Throwable error) {}

    /**
     * @param endpoint   null outside of requests
     * @param stackTrace null without an exception
     */
    record Snapshot(String level, long time, String logger, String thread, String endpoint,
                    String message, String stackTrace) {

        private int length() {
            return message.length() + (stackTrace == null ? 0 : stackTrace.length());
        }
    }

    static void setLevel(String name) {
        int value = LEVELS.indexOf(name);
        if (value >= 0) {
            level = value;
        }
    }

    static void disable() {
        level = OFF;
    }

    /** Checked first, since formatting a message takes time. */
    public static boolean isWanted(String lineLevel) {
        int value = severity(lineLevel);
        return value > OFF && value <= level;
    }

    public static void record(String lineLevel, long time, String logger, String message, Throwable error) {
        int severity = severity(lineLevel);
        Request request = currentRequest(error);
        String text = shorten(message == null ? "" : message, MAX_MESSAGE_LENGTH);
        synchronized (LogRecorder.class) {
            boolean severe = severity == ERROR;
            List<Line> kept = severe ? errors : others;
            if (kept.size() >= (severe ? MAX_ERRORS : MAX_OTHERS)) {
                drop(severity);
                return;
            }
            kept.add(new Line(lines++, severity, time, shorten(logger == null ? "" : logger, MAX_NAME_LENGTH),
                    shorten(Thread.currentThread().getName(), MAX_NAME_LENGTH), request, text, error));
        }
    }

    public static void enterRequest() {
        Request request = REQUEST.get();
        if (request == null) {
            request = new Request();
            REQUEST.set(request);
        }
        request.depth++; // A request can be forwarded within another.
    }

    /** @param error the exception that the request ended with, or null */
    public static void exitRequest(String method, Object route, Throwable error) {
        Request request = REQUEST.get();
        if (request == null || --request.depth > 0) {
            return;
        }
        request.endpoint = shorten(method + " " + RequestMetrics.path(route), MAX_NAME_LENGTH);
        REQUEST.remove();
        if (error != null) {
            FAILURE.set(new Failure(new WeakReference<>(error), request));
        }
    }

    /** Formats and masks the lines here, on the agent's own thread, so that the app doesn't wait for it. */
    static List<Snapshot> drain() {
        List<Line> drained;
        synchronized (LogRecorder.class) {
            drained = errors; // First, so that they're the last to go if there's too much text.
            drained.addAll(others);
            errors = new ArrayList<>();
            others = new ArrayList<>();
        }

        SortedMap<Long, Snapshot> byOrder = new TreeMap<>();
        int length = 0;
        for (Line line : drained) {
            if (line.level > level) {
                continue; // The level has changed since.
            }
            Snapshot snapshot = new Snapshot(LEVELS.get(line.level), line.time, line.logger, line.thread,
                    line.request == null ? null : line.request.endpoint, SecretMasker.mask(line.message),
                    line.error == null ? null : SecretMasker.mask(StackTraces.format(line.error)));
            length += snapshot.length();
            if (length > MAX_BATCH_LENGTH) {
                synchronized (LogRecorder.class) {
                    drop(line.level);
                }
            } else {
                byOrder.put(line.order, snapshot);
            }
        }
        List<Snapshot> snapshots = new ArrayList<>(byOrder.values());
        addDropped(snapshots);
        return snapshots;
    }

    private static synchronized void addDropped(List<Snapshot> snapshots) {
        if (dropped > 0) {
            snapshots.add(new Snapshot(LEVELS.get(droppedLevel), System.currentTimeMillis(), "monitoring-agent", "", null,
                    "Too many log lines at once. " + dropped + " more were left out.", null));
        }
        dropped = 0;
        droppedLevel = LEVELS.size();
    }

    private static void drop(int lineLevel) {
        dropped++;
        droppedLevel = Math.min(droppedLevel, lineLevel);
    }

    private static Request currentRequest(Throwable error) {
        Request request = REQUEST.get();
        Failure failure = request == null && error != null ? FAILURE.get() : null;
        if (failure == null) {
            return request;
        }
        Throwable ended = failure.error.get();
        return ended != null && (isCausedBy(error, ended) || isCausedBy(ended, error)) ? failure.request : null;
    }

    private static boolean isCausedBy(Throwable error, Throwable cause) {
        Throwable t = error;
        for (int i = 0; t != null && i < 50; i++) {
            if (t == cause) {
                return true;
            }
            t = t.getCause();
        }
        return false;
    }

    private static int severity(String name) {
        return name.equals("FATAL") ? ERROR : LEVELS.indexOf(name);
    }

    private static String shorten(String value, int max) {
        return value.length() > max ? value.substring(0, max) : value;
    }
}
