package com.ayush.monitoring.demo.server.metrics;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** One row of the database queries table on the service details page. */
public record QuerySummary(long id, String sql, long executions, double perMinute,
                           double avgMs, double p95Ms, double maxMs, double errorPercent) {

    private static final Pattern VERB = Pattern.compile("^[\\s(]*([A-Za-z]+)\\b(?!\\))");

    /** These use FROM without naming a table. */
    private static final Pattern FUNCTIONS = Pattern.compile("(?i)\\b(?:extract|trim|substring|substr)\\s*\\([^()]*\\)");
    private static final Pattern TABLE = Pattern.compile(
            "(?i)\\b(?:from|into|update|table)\\s+(?:(?:ignore|low_priority|if|not|exists)\\s+)*([\\w$`.]+)");

    /** What the query does, such as SELECT. */
    public String verb() {
        return verbOf(sql);
    }

    /** The main table, or the rest of the query if it doesn't use one. */
    public String target() {
        return targetOf(sql);
    }

    static String verbOf(String sql) {
        Matcher verb = VERB.matcher(sql);
        return verb.find() ? verb.group(1).toUpperCase(Locale.ROOT) : "SQL";
    }

    static String targetOf(String sql) {
        Matcher table = TABLE.matcher(FUNCTIONS.matcher(sql).replaceAll(""));
        if (table.find()) {
            return table.group(1).replace("`", "");
        }
        String rest = VERB.matcher(sql).replaceFirst("").strip();
        return rest.isEmpty() ? sql : rest;
    }
}
