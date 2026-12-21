package com.ayush.monitoring.agent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Transactions: one request, or one run of a scheduled or async method, with the queries and outgoing
 * HTTP calls it made and the error it ended with. Their counts and durations go to {@link RequestMetrics}; a few of them are
 * kept whole as traces. Public because code inlined into Spring and the app calls it.
 *
 * <p>A transaction follows its thread. Queries run on other threads, such as in a CompletableFuture,
 * are counted on their own but not in the transaction.
 */
public final class TransactionTracer {

    /** Method name used for scheduled and async methods, which have no HTTP method. */
    static final String BACKGROUND = "JOB";

    /** What a segment is: a database query or an outgoing HTTP call. */
    static final String DB = "DB";
    static final String HTTP = "HTTP";

    /** Database and HTTP calls kept per trace. Later ones are only counted. */
    static final int MAX_SEGMENTS = 200;

    /** Per minute: the slowest trace of up to this many transactions, and up to this many failed ones. */
    private static final int MAX_NAMES = 100;
    private static final int MAX_FAILED = 10;
    private static final int MAX_ROUTE_LENGTH = 255;

    private static final ThreadLocal<Trace> CURRENT = new ThreadLocal<>();

    private static final Map<String, Trace> SLOWEST = new HashMap<>();
    private static final List<Trace> FAILED = new ArrayList<>();
    private static volatile boolean enabled = true;

    private TransactionTracer() {}

    static final class Trace {
        final String id = newId();
        final long startEpochMs = System.currentTimeMillis();
        final long startNanos = System.nanoTime();
        final List<Segment> segments = new ArrayList<>();
        int depth = 1;
        String method;
        String route;
        int status;
        long durationMicros;
        long dbCalls;
        long dbMicros;
        long externalCalls;
        long externalMicros;
        boolean truncated;
        String errorFingerprint;
        String errorType;
        String errorMessage;

        boolean failed() {
            return status >= 500 || errorFingerprint != null;
        }
    }

    /**
     * One database or HTTP call, or several identical ones in a row, such as the queries of an N+1 loop.
     * The name is the SQL, or the method and URL. HTTP calls in a row are only grouped if they got the same status.
     */
    static final class Segment {
        final String kind;
        final String name;
        /** The HTTP status code, 0 if there was no response. Always 0 for queries */
        final int status;
        final long offsetMicros;
        long durationMicros;
        long endMicros;
        long count;
        long errors;

        Segment(String kind, String name, int status, long offsetMicros) {
            this.kind = kind;
            this.name = name;
            this.status = status;
            this.offsetMicros = offsetMicros;
        }
    }

    // ---- Requests, from DispatcherServlet.doDispatch ----

    /**
     * @param parked   the transaction of an async request, coming back for its second dispatch
     * @param canStart false for error pages, forwards and includes, which belong to another request
     */
    public static void enterRequest(Object parked, boolean canStart) {
        if (!enabled) {
            return;
        }
        Trace current = CURRENT.get();
        if (current != null) {
            current.depth++;
        } else if (parked instanceof Trace trace) {
            trace.depth = 1;
            CURRENT.set(trace);
        } else if (canStart) {
            CURRENT.set(new Trace());
        }
    }

    /**
     * For a dispatch that doesn't end the transaction. Returns the transaction to keep with the
     * request if it continues asynchronously, otherwise null.
     */
    public static Object leaveRequest(boolean asyncStarted) {
        Trace trace = CURRENT.get();
        if (trace == null || --trace.depth > 0) {
            return null;
        }
        CURRENT.remove();
        return asyncStarted ? trace : null;
    }

    /** @param errorFingerprint the error that the request ended with, as ErrorMetrics grouped it, or null */
    public static void finishRequest(String method, Object route, int status, long durationNanos,
                                     Throwable error, String errorFingerprint) {
        Trace trace = CURRENT.get();
        if (trace == null || --trace.depth > 0) {
            return;
        }
        CURRENT.remove();
        finish(trace, RequestMetrics.method(method), RequestMetrics.path(route), status, durationNanos,
                error, errorFingerprint);
    }

    // ---- Scheduled and async methods ----

    /** Returns true if this starts a transaction, false if the method runs within another one. */
    public static boolean startBackground() {
        if (!enabled || CURRENT.get() != null) {
            return false;
        }
        CURRENT.set(new Trace());
        return true;
    }

    /**
     * @param kind   "Scheduled" or "Async"
     * @param type   the class that declares the method
     * @param method the method's name
     */
    public static void finishBackground(String kind, String type, String method, Throwable error) {
        Trace trace = CURRENT.get();
        if (trace == null) {
            return;
        }
        CURRENT.remove();
        long duration = System.nanoTime() - trace.startNanos;
        String name = shorten(type.substring(type.lastIndexOf('.') + 1) + "." + method, MAX_ROUTE_LENGTH);
        int status = error == null ? 200 : 500;
        RequestMetrics.recordBackground(name, status, duration);
        // Same place as Spring's error handler records it with, so the trace links to that error.
        String fingerprint = error == null ? null : ErrorMetrics.fingerprint(error, kind + " method");
        finish(trace, BACKGROUND, name, status, duration, error, fingerprint);
    }

    // ---- Queries from JDBC drivers, and calls from HTTP clients ----

    /** Adds a finished query to the thread's transaction, if it has one. */
    static void query(String sql, long startNanos, long durationNanos, boolean error) {
        Trace trace = CURRENT.get();
        if (trace != null) {
            long micros = Math.max(0, durationNanos / 1_000);
            trace.dbCalls++;
            trace.dbMicros += micros;
            addSegment(trace, DB, sql, 0, startNanos, micros, error);
        }
    }

    /** Adds a finished HTTP call to the thread's transaction, if it has one. */
    static void external(String name, long startNanos, long durationNanos, int status, boolean error) {
        Trace trace = CURRENT.get();
        if (trace != null) {
            long micros = Math.max(0, durationNanos / 1_000);
            trace.externalCalls++;
            trace.externalMicros += micros;
            addSegment(trace, HTTP, name, status, startNanos, micros, error);
        }
    }

    private static void addSegment(Trace trace, String kind, String name, int status, long startNanos,
                                   long micros, boolean error) {

        List<Segment> segments = trace.segments;
        Segment last = segments.isEmpty() ? null : segments.get(segments.size() - 1);
        long offset = Math.max(0, (startNanos - trace.startNanos) / 1_000);
        Segment segment;
        if (last != null && last.kind.equals(kind) && last.name.equals(name) && last.status == status) {
            segment = last;
        } else if (segments.size() < MAX_SEGMENTS) {
            segment = new Segment(kind, name, status, offset);
            segments.add(segment);
        } else {
            trace.truncated = true;
            return;
        }
        segment.count++;
        segment.durationMicros += micros;
        segment.endMicros = offset + micros;
        if (error) {
            segment.errors++;
        }
    }

    // ---- Sampling ----

    private static void finish(Trace trace, String method, String route, int status, long durationNanos,
                               Throwable error, String errorFingerprint) {
        trace.method = method;
        trace.route = route;
        trace.status = status;
        trace.durationMicros = Math.max(0, durationNanos / 1_000);
        if (error != null) {
            trace.errorFingerprint = errorFingerprint;
            trace.errorType = ErrorMetrics.typeOf(error);
            trace.errorMessage = ErrorMetrics.messageOf(error);
        }
        keep(trace);
    }

    /** Keeps every failed one, up to a limit, and otherwise the slowest of each transaction. */
    private static void keep(Trace trace) {
        synchronized (SLOWEST) {
            if (!enabled) {
                return;
            }
            if (trace.failed() && FAILED.size() < MAX_FAILED) {
                FAILED.add(trace);
                return;
            }
            String name = trace.method + " " + trace.route;
            Trace slowest = SLOWEST.get(name);
            if (slowest == null ? SLOWEST.size() < MAX_NAMES : trace.durationMicros > slowest.durationMicros) {
                SLOWEST.put(name, trace);
            }
        }
    }

    /** Returns the traces kept since the last call and starts again. */
    static List<Trace> drain() {
        synchronized (SLOWEST) {
            List<Trace> traces = new ArrayList<>(FAILED);
            traces.addAll(SLOWEST.values());
            FAILED.clear();
            SLOWEST.clear();
            return traces;
        }
    }

    static void disable() {
        synchronized (SLOWEST) {
            enabled = false;
            FAILED.clear();
            SLOWEST.clear();
        }
    }

    private static String newId() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        return String.format("%016x%016x", random.nextLong(), random.nextLong());
    }

    private static String shorten(String value, int max) {
        return value.length() > max ? value.substring(0, max) : value;
    }
}
