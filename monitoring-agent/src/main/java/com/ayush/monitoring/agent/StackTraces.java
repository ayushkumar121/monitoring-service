package com.ayush.monitoring.agent;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/** Turns exceptions into text, like printStackTrace but limited in size and optionally without messages. */
final class StackTraces {

    static final int MAX_LENGTH = 10_000;
    private static final int MAX_FRAMES = 100;
    private static final int SHAPE_FRAMES = 10;

    private StackTraces() {}

    static String format(Throwable error, boolean includeMessages) {
        StringBuilder out = new StringBuilder();
        Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        StackTraceElement[] outer = {};
        for (Throwable t = error; t != null && seen.add(t) && out.length() < MAX_LENGTH; t = t.getCause()) {
            out.append(t == error ? "" : "Caused by: ").append(t.getClass().getName());
            String message = includeMessages ? message(t) : null;
            if (message != null) {
                out.append(": ").append(message);
            }
            out.append('\n');

            StackTraceElement[] frames = t.getStackTrace();
            int inCommon = framesInCommon(frames, outer);
            int shown = Math.min(frames.length - inCommon, MAX_FRAMES);
            for (int i = 0; i < shown; i++) {
                StackTraceElement f = frames[i];
                out.append("    at ").append(f.getClassName()).append('.').append(f.getMethodName())
                        .append('(').append(source(f)).append(")\n");
            }
            if (shown < frames.length) {
                out.append("    ... ").append(frames.length - shown).append(" more\n");
            }
            outer = frames;
        }
        return out.length() > MAX_LENGTH ? out.substring(0, MAX_LENGTH) : out.toString();
    }

    /**
     * What makes two errors the same: the types of the exception and its causes, and the methods they
     * came from. Leaves out messages and line numbers, and the numbers in generated class names.
     */
    static String shape(Throwable error) {
        StringBuilder out = new StringBuilder();
        Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Throwable t = error; t != null && seen.add(t); t = t.getCause()) {
            out.append(t.getClass().getName()).append('\n');
            StackTraceElement[] frames = t.getStackTrace();
            for (int i = 0; i < Math.min(frames.length, SHAPE_FRAMES); i++) {
                out.append(frames[i].getClassName()).append('.').append(frames[i].getMethodName()).append('\n');
            }
        }
        return out.toString().replaceAll("0x[0-9a-f]+|\\d+", "N");
    }

    /** Null if there is none. An exception's own getMessage could fail too. */
    static String message(Throwable error) {
        try {
            String message = error.getMessage();
            return message == null || message.isBlank() ? null : message;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static int framesInCommon(StackTraceElement[] frames, StackTraceElement[] outer) {
        int count = 0;
        while (count < frames.length && count < outer.length
                && frames[frames.length - 1 - count].equals(outer[outer.length - 1 - count])) {
            count++;
        }
        return count;
    }

    private static String source(StackTraceElement frame) {
        if (frame.isNativeMethod()) {
            return "Native Method";
        }
        if (frame.getFileName() == null) {
            return "Unknown Source";
        }
        return frame.getLineNumber() >= 0 ? frame.getFileName() + ":" + frame.getLineNumber() : frame.getFileName();
    }
}
