package com.ayush.monitoring.demo.server.metrics;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.LongFunction;

/**
 * The period shown on a page, split into equal steps for the charts.
 *
 * @param minutes set when the range is "the last N minutes" rather than fixed times
 */
public record TimeRange(Integer minutes, long from, long to, long stepMs) {

    private static final int DEFAULT_MINUTES = 30;
    private static final long MAX_MS = Duration.ofDays(90).toMillis();
    private static final int MAX_POINTS = 60;
    private static final long[] STEPS_MINUTES = {1, 2, 5, 10, 15, 30, 60, 180, 360, 720, 1_440, 2_880};

    /**
     * Reads the parameters sent by the time-range-input component: either minutes, or from and to
     * in epoch milliseconds. Falls back to the last 30 minutes.
     */
    public static TimeRange of(Integer minutes, Long from, Long to) {
        if (from != null && to != null) {
            return create(null, from, to);
        }
        int last = minutes == null ? DEFAULT_MINUTES : minutes;
        long now = System.currentTimeMillis();
        return create(last, now - Duration.ofMinutes(last).toMillis(), now);
    }

    private static TimeRange create(Integer minutes, long from, long to) {
        if (from < 0 || to <= from || to - from > MAX_MS) {
            throw new IllegalArgumentException("invalid time range");
        }
        long stepMs = 0;
        for (long step : STEPS_MINUTES) {
            stepMs = Duration.ofMinutes(step).toMillis();
            if (to - from <= stepMs * MAX_POINTS) {
                break;
            }
        }
        return new TimeRange(minutes, from, to, stepMs);
    }

    /** For links that should keep the same range. */
    public String query() {
        return minutes != null ? "minutes=" + minutes : "from=" + from + "&to=" + to;
    }

    /** The period of the same length just before this one. */
    TimeRange previous() {
        return new TimeRange(null, from - (to - from), from, stepMs);
    }

    public double totalMinutes() {
        return (to - from) / 60_000.0;
    }

    /** One item per step, oldest first. The last step is shorter if the range doesn't divide evenly. */
    <T> List<T> fill(LongFunction<T> emptyPointAt) {
        List<T> points = new ArrayList<>();
        for (long start = from; start < to; start += stepMs) {
            points.add(emptyPointAt.apply(start));
        }
        return points;
    }

    double minutesInStep(int step) {
        return Math.min(stepMs, to - from - step * stepMs) / 60_000.0;
    }
}
