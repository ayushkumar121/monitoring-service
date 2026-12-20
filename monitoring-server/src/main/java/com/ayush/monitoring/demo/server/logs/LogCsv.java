package com.ayush.monitoring.demo.server.logs;

import java.io.PrintWriter;
import java.time.Instant;

/** Writes log lines as a CSV file. */
public final class LogCsv {

    private LogCsv() {}

    public static void writeHeader(PrintWriter out) {
        out.print("time,level,logger,thread,endpoint,message,stackTrace\r\n");
    }

    public static void write(LogLine line, PrintWriter out) {
        out.print(String.join(",", Instant.ofEpochMilli(line.loggedAt()).toString(), line.level(), cell(line.logger()),
                cell(line.thread()), cell(line.endpoint()), cell(line.message()), cell(line.stackTrace())));
        out.print("\r\n");
    }

    private static String cell(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        // A leading quote stops spreadsheets from running text such as "=1+1" as a formula.
        String text = "=+-@\t\r".indexOf(value.charAt(0)) >= 0 ? "'" + value : value;
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }
}
