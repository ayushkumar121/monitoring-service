package com.ayush.monitoring.agent;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Replaces values in SQL with "?", so that no customer data leaves the app and queries that differ
 * only in their values count as one. Also removes comments and extra whitespace.
 */
final class SqlNormalizer {

    static final int MAX_LENGTH = 1_000;

    /** Values past this point can't affect the shortened result much, and huge bulk inserts stay cheap. */
    private static final int MAX_INPUT = 20_000;

    /** A list of values in brackets. Possessive (*+), so long lists can't overflow the stack. */
    private static final Pattern VALUES = Pattern.compile("\\([?, ]*+\\)");

    private SqlNormalizer() {}

    static String normalize(String sql) {
        boolean cut = sql.length() > MAX_INPUT;
        String result = shortenLists(replaceValues(sql, cut ? MAX_INPUT : sql.length()), cut).strip();
        if (result.isEmpty()) {
            return "(empty)";
        }
        return result.length() > MAX_LENGTH ? result.substring(0, MAX_LENGTH) : result;
    }

    /** Turns (?, ?, ?) into (?, ...) and repeated lists, as in bulk inserts, into one. */
    private static String shortenLists(String sql, boolean cut) {
        StringBuilder out = new StringBuilder();
        Matcher list = VALUES.matcher(sql);
        int end = 0;
        boolean repeated = false;
        while (list.find()) {
            String between = sql.substring(end, list.start());
            if (end > 0 && between.strip().equals(",")) {
                if (!repeated) {
                    out.append(", ...");
                    repeated = true;
                }
            } else {
                String values = list.group();
                out.append(between).append(values.indexOf(',') < 0 ? values : "(?, ...)");
                repeated = false;
            }
            end = list.end();
        }
        // If the input was cut inside a bulk insert, the rest is part of a list.
        return cut && repeated ? out.toString() : out.append(sql, end, sql.length()).toString();
    }

    private static String replaceValues(String sql, int length) {
        StringBuilder out = new StringBuilder(Math.min(length, 1_024));
        int i = 0;
        while (i < length) {
            char c = sql.charAt(i);
            char next = i + 1 < length ? sql.charAt(i + 1) : 0;

            if (c == '\'' || c == '"') {
                i = endOfQuoted(sql, i, length);
                out.append('?');
            } else if (c == '`') {
                int end = endOfQuoted(sql, i, length);
                out.append(sql, i, end);
                i = end;
            } else if (c == '/' && next == '*') {
                int end = sql.indexOf("*/", i + 2);
                i = end < 0 || end + 2 > length ? length : end + 2;
                space(out);
            } else if (c == '#' || c == '-' && next == '-' && (i + 2 >= length || Character.isWhitespace(sql.charAt(i + 2)))) {
                int end = sql.indexOf('\n', i);
                i = end < 0 || end > length ? length : end;
            } else if (Character.isWhitespace(c)) {
                space(out);
                i++;
            } else if (isDigit(c) || c == '.' && isDigit(next) && !endsWithName(out)) {
                if (endsWithName(out)) {
                    out.append(c); // Part of a name, such as address2.
                    i++;
                } else {
                    while (i < length && (isNamePart(sql.charAt(i)) || sql.charAt(i) == '.')) {
                        i++;
                    }
                    out.append('?');
                }
            } else {
                out.append(c);
                i++;
            }
        }
        return out.toString();
    }

    private static int endOfQuoted(String sql, int start, int length) {
        char quote = sql.charAt(start);
        int i = start + 1;
        while (i < length) {
            char c = sql.charAt(i);
            if (c == '\\' && quote != '`') {
                i += 2;
            } else if (c == quote) {
                if (i + 1 < length && sql.charAt(i + 1) == quote) {
                    i += 2; // A doubled quote is an escaped one.
                } else {
                    return i + 1;
                }
            } else {
                i++;
            }
        }
        return length;
    }

    private static void space(StringBuilder out) {
        if (!out.isEmpty() && out.charAt(out.length() - 1) != ' ') {
            out.append(' ');
        }
    }

    private static boolean endsWithName(StringBuilder out) {
        return !out.isEmpty() && (isNamePart(out.charAt(out.length() - 1)) || out.charAt(out.length() - 1) == '`');
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean isNamePart(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '$';
    }
}
