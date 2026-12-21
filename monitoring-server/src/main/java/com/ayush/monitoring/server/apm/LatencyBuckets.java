package com.ayush.monitoring.server.apm;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** Durations grouped into ranges, so percentiles can be worked out across windows and instances. */
public final class LatencyBuckets {

    /** Upper bounds in ms; a last bucket holds everything slower. Must match LatencyRegistry in the agent. */
    private static final double[] BOUNDS_MS = {5, 10, 25, 50, 100, 250, 500, 1_000, 2_500, 5_000, 10_000};

    public static final int COUNT = BOUNDS_MS.length + 1;

    /** For queries that read or write the bucket_0..bucket_11 columns. */
    static final String COLUMNS = join("bucket_%d");
    static final String PLACEHOLDERS = join("?");
    public static final String SUMS = join("SUM(bucket_%1$d) AS bucket_%1$d");

    private LatencyBuckets() {}

    /** Needs the columns from {@link #SUMS} and max_micros. */
    public static double p95Ms(ResultSet rs) throws SQLException {
        long[] buckets = new long[COUNT];
        for (int i = 0; i < COUNT; i++) {
            buckets[i] = rs.getLong("bucket_" + i);
        }
        return percentileMs(95, buckets, rs.getLong("max_micros") / 1_000.0);
    }

    /** An estimate: assumes durations are spread evenly within each bucket. */
    static double percentileMs(double percentile, long[] buckets, double maxMs) {
        long total = 0;
        for (long bucket : buckets) {
            total += bucket;
        }
        if (total == 0) {
            return 0;
        }

        double rank = percentile / 100 * total;
        long seen = 0;
        for (int i = 0; i < buckets.length; i++) {
            if (buckets[i] > 0 && seen + buckets[i] >= rank) {
                double lower = i == 0 ? 0 : BOUNDS_MS[i - 1];
                double upper = i < BOUNDS_MS.length ? Math.min(BOUNDS_MS[i], maxMs) : maxMs;
                return lower + (upper - lower) * (rank - seen) / buckets[i];
            }
            seen += buckets[i];
        }
        return maxMs;
    }

    private static String join(String format) {
        return IntStream.range(0, COUNT)
                .mapToObj(i -> String.format(format, i))
                .collect(Collectors.joining(", "));
    }
}
