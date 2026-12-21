package com.ayush.monitoring.agent;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Pattern;

/** Outgoing HTTP calls, added to the transaction that makes them. Public because code inlined into Spring calls it. */
public final class ExternalCalls {

    private static final int MAX_NAME_LENGTH = 1_000;

    /** Path parts that are most likely ids: numbers, UUIDs and long hex or mixed strings. */
    private static final Pattern ID = Pattern.compile(
            "\\d+|[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}|[0-9a-fA-F]{16,}"
                    + "|(?=[A-Za-z0-9_-]*\\d)[A-Za-z0-9_-]{20,}");

    private static final ThreadLocal<int[]> DEPTH = ThreadLocal.withInitial(() -> new int[1]);

    private ExternalCalls() {}

    public static boolean isNested() {
        return DEPTH.get()[0] > 0;
    }

    /** Returns the start time. Every call must be followed by {@link #exit}. */
    public static long enter() {
        DEPTH.get()[0]++;
        return System.nanoTime();
    }

    /**
     * @param name   null to ignore this call, as for nested ones
     * @param status the response's status code, or 0 if there was no response
     */
    public static void exit(String name, long startNanos, int status, boolean error) {
        long duration = System.nanoTime() - startNanos;
        int[] depth = DEPTH.get();
        depth[0] = Math.max(0, depth[0] - 1);
        if (name != null) {
            TransactionTracer.external(name, startNanos, duration, status, error);
        }
    }

    /**
     * The method and URL without its query, with ids replaced by {id}, so that calls for different
     * orders look the same, e.g. GET https://api.example.com/orders/{id}.
     */
    public static String name(String method, URI uri) {
        StringBuilder name = new StringBuilder(method.toUpperCase(Locale.ROOT)).append(' ');
        if (uri.getScheme() != null) {
            name.append(uri.getScheme()).append("://");
        }
        if (uri.getHost() != null) {
            name.append(uri.getHost());
            if (uri.getPort() != -1) {
                name.append(':').append(uri.getPort());
            }
        }
        String path = uri.getRawPath();
        if (path != null) {
            for (String part : path.split("/", -1)) {
                if (!part.isEmpty()) {
                    name.append('/').append(ID.matcher(part).matches() ? "{id}" : part);
                }
            }
            if (path.endsWith("/") && path.length() > 1) {
                name.append('/');
            }
        }
        return name.length() > MAX_NAME_LENGTH ? name.substring(0, MAX_NAME_LENGTH) : name.toString();
    }
}
