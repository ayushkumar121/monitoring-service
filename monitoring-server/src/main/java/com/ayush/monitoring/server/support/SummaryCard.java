package com.ayush.monitoring.server.support;

import java.util.Locale;

/**
 * One card at the top of a service page.
 *
 * @param change     compared with the period before, or null if there's nothing to compare with
 * @param tone       how the change is colored: neutral, good, warning or bad
 * @param series     the field of the points on the page that the trend line shows
 */
public record SummaryCard(String label, String value, String unit, String change, String tone,
                          String series, String color) {

    private static final String NO_VALUE = "–";
    private static final double STEADY_PERCENT = 5;
    private static final double STEADY_POINTS = 0.1;

    public static SummaryCard p95(Double ms, Double previousMs) {
        boolean seconds = ms != null && ms >= 10_000;
        return new SummaryCard("p95 latency",
                ms == null ? NO_VALUE : compact(seconds ? ms / 1_000 : ms), seconds ? "s" : "ms",
                percentChange(ms, previousMs), tone(ms, previousMs, STEADY_PERCENT, "warning"),
                "p95Ms", "#f47230");
    }

    /** More or less traffic is neither good nor bad. */
    public static SummaryCard throughput(double perMinute, Double previousPerMinute) {
        return new SummaryCard("Throughput", compact(perMinute), "rpm",
                percentChange(perMinute, previousPerMinute), "neutral",
                "requestsPerMinute", "#257de0");
    }

    public static SummaryCard errorRate(Double percent, Double previousPercent) {
        return percentage("Error rate", percent, previousPercent, "bad", "errorPercent", "#ec4647");
    }

    public static SummaryCard errors(double count, Double previousCount) {
        return new SummaryCard("Errors", compact(count), "unhandled",
                percentChange(count, previousCount), tone(count, previousCount, STEADY_PERCENT, "bad"),
                "errors", "#6a4ce2");
    }

    public static SummaryCard requests(double count, Double previousCount) {
        return count("Requests", count, "total", previousCount, "requestsPerMinute", "#257de0");
    }

    public static SummaryCard uniqueIps(double count, Double previousCount) {
        return count("Unique IPs", count, "", previousCount, "uniqueIps", "#00886d");
    }

    public static SummaryCard botTraffic(Double percent, Double previousPercent) {
        return percentage("Bot traffic", percent, previousPercent, "warning", "botPercent", "#f47230");
    }

    public static SummaryCard countries(double count, Double previousCount) {
        return count("Countries", count, "", previousCount, "countries", "#6a4ce2");
    }

    /** More or fewer of these is neither good nor bad. */
    private static SummaryCard count(String label, double count, String unit, Double previousCount,
                                     String series, String color) {
        return new SummaryCard(label, compact(count), unit, percentChange(count, previousCount), "neutral", series, color);
    }

    private static SummaryCard percentage(String label, Double percent, Double previousPercent, String worse,
                                          String series, String color) {
        String change = null;
        String tone = "neutral";
        if (percent != null && previousPercent != null) {
            double points = percent - previousPercent;
            boolean steady = Math.abs(points) < STEADY_POINTS;
            change = steady ? "steady" : arrow(points) + decimal(Math.abs(points)) + " pts";
            tone = steady ? "neutral" : points > 0 ? worse : "good";
        }
        return new SummaryCard(label, percent == null ? NO_VALUE : decimal(percent), "%", change, tone, series, color);
    }

    private static String percentChange(Double value, Double previous) {
        if (value == null || previous == null) {
            return null;
        }
        if (previous == 0) {
            return value == 0 ? "steady" : "new";
        }
        double percent = 100 * (value - previous) / previous;
        if (Math.abs(percent) < STEADY_PERCENT) {
            return "steady";
        }
        return arrow(percent) + (percent > 999 ? ">999" : Math.round(Math.abs(percent))) + "%";
    }

    private static String tone(Double value, Double previous, double steadyPercent, String worse) {
        if (value == null || previous == null || Math.abs(value - previous) <= previous * steadyPercent / 100) {
            return "neutral";
        }
        return value > previous ? worse : "good";
    }

    private static String arrow(double change) {
        return change > 0 ? "↑ " : "↓ ";
    }

    /** 0.4, 42, 1.2k, 3.5M */
    static String compact(double value) {
        if (value >= 999_950) {
            return decimal(value / 1_000_000) + "M";
        }
        if (value >= 999.5) {
            return decimal(value / 1_000) + "k";
        }
        return value < 9.95 ? decimal(value) : String.valueOf(Math.round(value));
    }

    private static String decimal(double value) {
        String text = String.format(Locale.ROOT, "%.1f", value);
        return text.endsWith(".0") ? text.substring(0, text.length() - 2) : text;
    }
}
