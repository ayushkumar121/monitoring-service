package com.ayush.monitoring.server.web;

import org.springframework.ui.Model;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

/** The tables on the dashboard's pages. */
public final class Tables {

    /** How many rows each table on the APM and traffic pages shows. */
    public static final int TOP = 5;

    /** The most that the pages listing all of them show. Agents also stop at 1,000 of each at a time. */
    public static final int ALL = 1_000;

    private Tables() {}

    /** A page listing all of them, and the same rows for its CSV download. */
    public static void addRows(Model model, JsonMapper json, List<?> rows) {
        model.addAttribute("rows", rows);
        model.addAttribute("rowsJson", json.writeValueAsString(rows));
        model.addAttribute("limit", ALL);
    }
}
