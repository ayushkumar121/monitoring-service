package com.ayush.monitoring.demo.server.logs;

/**
 * @param level  the least severe lines to show
 * @param text   to find in the message, logger, thread, endpoint or stack trace. Empty for all
 * @param before only lines before this one, or null
 */
public record LogFilter(LogLevel level, String text, Position before) {

    /** Where a line is in the list. Lines can share a time, so it also needs the id. */
    public record Position(long loggedAt, long id) {

        /** Reads what {@link #toString} writes, or null if there's nothing to read. */
        static Position parse(String value) {
            if (value == null || value.isEmpty()) {
                return null;
            }
            if (!value.matches("\\d{1,18}-\\d{1,18}")) {
                throw new IllegalArgumentException("invalid position");
            }
            String[] parts = value.split("-");
            return new Position(Long.parseLong(parts[0]), Long.parseLong(parts[1]));
        }

        @Override
        public String toString() {
            return loggedAt + "-" + id;
        }
    }

    private static final int MAX_TEXT_LENGTH = 200;

    public static LogFilter of(LogLevel level, String text, String before) {
        String search = text == null ? "" : text.strip();
        if (search.length() > MAX_TEXT_LENGTH) {
            throw new IllegalArgumentException("text is too long");
        }
        return new LogFilter(level == null || level == LogLevel.OFF ? LogLevel.DEBUG : level, search, Position.parse(before));
    }
}
