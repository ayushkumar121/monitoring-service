package com.ayush.monitoring.agent;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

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
    private static final int INFO = 3;

    /**
     * What may wait in memory while the server is slow or down. The last part is only for errors, so
     * that a flood of other lines can't push them out.
     */
    private static final int MAX_LINES = 10_000;
    private static final int MAX_LENGTH = 10_000_000;
    private static final double SHARE_OF_OTHERS = 0.8;

    /** What's sent at once. */
    private static final int MAX_BATCH_LINES = 500;
    private static final int MAX_BATCH_LENGTH = 1_000_000;
    private static final int MAX_NAME_LENGTH = 255;
    private static final int MAX_MESSAGE_LENGTH = 4_000;

    private static final ThreadLocal<Request> REQUEST = new ThreadLocal<>();
    private static final ThreadLocal<Failure> FAILURE = new ThreadLocal<>();

    /** Until the server says otherwise. */
    private static volatile int level = WARN;

    /**
     * False until the server has answered. Meanwhile INFO lines are kept too, so that the app's startup
     * lines aren't lost if the server asks for them. Lines below the server's level are dropped before
     * they're sent.
     */
    private static volatile boolean levelKnown;

    private static final Deque<Line> LINES = new ArrayDeque<>();
    private static long length;
    private static long dropped;
    private static int droppedLevel = LEVELS.size();

    private LogRecorder() {}

    /** The request that a thread is handling. Its endpoint is null until it has been matched. */
    private static final class Request {
        private volatile String endpoint;
        private int depth;
    }

    /** An exception that ended a request. Tomcat logs it after the request has left Spring. */
    private record Failure(WeakReference<Throwable> error, Request request) {}

    private record Line(int level, long time, String logger, String thread, Request request,
                        String message, Throwable error) {}

    /**
     * @param endpoint   null outside of requests
     * @param stackTrace null without an exception
     */
    record Snapshot(String level, long time, String logger, String thread, String endpoint,
                    String message, String stackTrace) {
    }

    static void setLevel(String name) {
        int value = LEVELS.indexOf(name);
        if (value >= 0) {
            level = value;
            levelKnown = true;
        }
    }

    static void disable() {
        level = OFF;
        levelKnown = true;
    }

    /** Checked first, since formatting a message takes time. */
    public static boolean isWanted(String lineLevel) {
        int value = severity(lineLevel);
        return value > OFF && value <= (levelKnown ? level : Math.max(level, INFO));
    }

    public static void record(String lineLevel, long time, String logger, String message, Throwable error) {
        int severity = severity(lineLevel);
        Request request = currentRequest(error);
        String text = shorten(message == null ? "" : message, MAX_MESSAGE_LENGTH);
        Line line = new Line(severity, time, shorten(logger == null ? "" : logger, MAX_NAME_LENGTH),
                shorten(Thread.currentThread().getName(), MAX_NAME_LENGTH), request, text, error);
        synchronized (LogRecorder.class) {
            double share = severity == ERROR ? 1 : SHARE_OF_OTHERS;
            if (LINES.size() < MAX_LINES * share && length < MAX_LENGTH * share) {
                LINES.addLast(line);
                length += text.length();
            } else {
                dropped++;
                droppedLevel = Math.min(droppedLevel, severity);
            }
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

    /** Called once Spring has found the method that will handle the request. */
    public static void matchRequest(String method, Object route) {
        Request request = REQUEST.get();
        if (request != null) {
            request.endpoint = shorten(method + " " + RequestMetrics.path(route), MAX_NAME_LENGTH);
        }
    }

    /** @param error the exception that the request ended with, or null */
    public static void exitRequest(String method, Object route, Throwable error) {
        Request request = REQUEST.get();
        if (request == null || --request.depth > 0) {
            return;
        }
        matchRequest(method, route);
        REQUEST.remove();
        if (error != null) {
            FAILURE.set(new Failure(new WeakReference<>(error), request));
        }
    }

    /**
     * The next lines to send, oldest first, or none. Formats stack traces here, on the agent's own
     * thread, so that the app doesn't wait for it.
     */
    static List<Snapshot> nextBatch() {
        // Only called once the agent has registered. A server that didn't send a level wants the default.
        levelKnown = true;
        List<Snapshot> batch = new ArrayList<>();
        int batchLength = 0;
        Line line;
        while (batch.size() < MAX_BATCH_LINES && batchLength < MAX_BATCH_LENGTH && (line = poll()) != null) {
            if (line.level > level) {
                continue; // The level has changed since.
            }
            String stackTrace = line.error == null ? null : StackTraces.format(line.error);
            batch.add(new Snapshot(LEVELS.get(line.level), line.time, line.logger, line.thread,
                    line.request == null ? null : line.request.endpoint, line.message, stackTrace));
            batchLength += line.message.length() + (stackTrace == null ? 0 : stackTrace.length());
        }
        addDropped(batch);
        return batch;
    }

    private static synchronized Line poll() {
        Line line = LINES.pollFirst();
        if (line != null) {
            length -= line.message.length();
        }
        return line;
    }

    /** Says so if lines were left out, after the ones that were logged before them. */
    private static synchronized void addDropped(List<Snapshot> batch) {
        if (dropped == 0 || !LINES.isEmpty()) {
            return;
        }
        batch.add(new Snapshot(LEVELS.get(droppedLevel), System.currentTimeMillis(), "monitoring-agent", "", null,
                "Too many log lines at once. " + dropped + " more were left out.", null));
        dropped = 0;
        droppedLevel = LEVELS.size();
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
