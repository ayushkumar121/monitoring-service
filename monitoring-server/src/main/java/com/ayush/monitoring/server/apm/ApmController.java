package com.ayush.monitoring.server.apm;

import com.ayush.monitoring.server.service.ServiceRepository;
import com.ayush.monitoring.server.web.NotFoundException;
import com.ayush.monitoring.server.web.Tables;
import com.ayush.monitoring.server.web.TimeRange;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import tools.jackson.databind.json.JsonMapper;

import java.security.Principal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The APM tab and the pages it links to: transactions, traces, queries and errors. */
@Controller
@RequestMapping("/dashboard/services/{id}")
@RequiredArgsConstructor
public class ApmController {

    /** How many traces a transaction's or an error's page lists. */
    private static final int TRACES = 10;

    private final ServiceRepository services;
    private final SummaryService summaries;
    private final EndpointRepository endpoints;
    private final QueryRepository queries;
    private final ErrorRepository errors;
    private final JvmRepository jvm;
    private final TransactionRepository transactions;
    private final JsonMapper json;

    @GetMapping("/apm")
    public String getApm(@PathVariable("id") long id, TimeRange range, Principal principal, Model model) {
        model.addAttribute("service", services.getForUser(principal.getName(), id));
        List<JvmPoint> jvmPoints = jvm.findPoints(id, range);
        model.addAttribute("cards", summaries.findCards(id, range));
        model.addAttribute("summaryPoints", json.writeValueAsString(summaries.findPoints(id, range)));
        model.addAttribute("endpoints", endpoints.findSummaries(id, range, Tables.TOP));
        model.addAttribute("queries", queries.findSummaries(id, range, Tables.TOP));
        model.addAttribute("errors", errors.findSummaries(id, range, Tables.TOP));
        model.addAttribute("hasJvm", jvmPoints.stream().anyMatch(p -> p.heapUsedMb() != null));
        model.addAttribute("jvmPoints", json.writeValueAsString(jvmPoints));
        return "service-details";
    }

    /** Requests, and runs of scheduled and async methods. */
    @GetMapping("/transactions")
    public String getTransactions(@PathVariable("id") long id, TimeRange range, Principal principal, Model model) {
        model.addAttribute("service", services.getForUser(principal.getName(), id));
        Tables.addRows(model, json, endpoints.findSummaries(id, range, Tables.ALL));
        return "transactions";
    }

    /** The page's old address, before transactions replaced endpoints. */
    @GetMapping("/endpoints")
    public String getEndpoints(TimeRange range) {
        return "redirect:/dashboard/services/{id}/transactions?" + range.query();
    }

    @GetMapping("/queries")
    public String getQueries(@PathVariable("id") long id, TimeRange range, Principal principal, Model model) {
        model.addAttribute("service", services.getForUser(principal.getName(), id));
        Tables.addRows(model, json, queries.findSummaries(id, range, Tables.ALL));
        return "queries";
    }

    @GetMapping("/errors")
    public String getErrors(@PathVariable("id") long id, TimeRange range, Principal principal, Model model) {
        model.addAttribute("service", services.getForUser(principal.getName(), id));
        Tables.addRows(model, json, errors.findSummaries(id, range, Tables.ALL));
        return "errors";
    }

    /** A full page, or just its charts and slowest traces when opened in the side panel. */
    @GetMapping({"/transaction", "/endpoint"})
    public String getTransaction(@PathVariable("id") long id,
                                 @RequestParam("method") String method,
                                 @RequestParam("route") String route,
                                 TimeRange range,
                                 Principal principal,
                                 Model model) {
        model.addAttribute("service", services.getForUser(principal.getName(), id));
        model.addAttribute("method", method);
        model.addAttribute("route", route);
        model.addAttribute("points", json.writeValueAsString(endpoints.findPoints(id, method, route, range)));
        addTraces(model, transactions.findSlowest(id, method, route, range, TRACES));
        return "transaction-details";
    }

    /** One transaction kept whole, with its database calls. */
    @GetMapping("/traces/{traceId}")
    public String getTrace(@PathVariable("id") long id,
                           @PathVariable("traceId") String traceId,
                           Principal principal,
                           Model model) {
        model.addAttribute("service", services.getForUser(principal.getName(), id));
        if (!traceId.matches("[0-9a-f]{32}")) {
            throw new NotFoundException();
        }
        TraceDetails trace = transactions.find(id, traceId).orElseThrow(NotFoundException::new);
        model.addAttribute("trace", trace);
        model.addAttribute("timelineJson", json.writeValueAsString(timeline(trace)));
        return "trace";
    }

    /** A full page, or just its charts when opened in the side panel. */
    @GetMapping("/queries/{queryId}")
    public String getQuery(@PathVariable("id") long id,
                           @PathVariable("queryId") long queryId,
                           TimeRange range,
                           Principal principal,
                           Model model) {
        model.addAttribute("service", services.getForUser(principal.getName(), id));
        model.addAttribute("sql", queries.findSql(id, queryId).orElseThrow(NotFoundException::new));
        model.addAttribute("points", json.writeValueAsString(queries.findPoints(queryId, range)));
        return "query-details";
    }

    /** A full page, or just its details when opened in the side panel. */
    @GetMapping("/errors/{errorId}")
    public String getError(@PathVariable("id") long id,
                           @PathVariable("errorId") long errorId,
                           TimeRange range,
                           Principal principal,
                           Model model) {
        model.addAttribute("service", services.getForUser(principal.getName(), id));
        ErrorDetails error = errors.find(id, errorId).orElseThrow(NotFoundException::new);
        model.addAttribute("error", error);
        model.addAttribute("points", json.writeValueAsString(errors.findPoints(errorId, range)));
        addTraces(model, transactions.findWithError(id, error.fingerprint(), range, TRACES));
        return "error-details";
    }

    /** A table of traces, and the same rows for its CSV download. */
    private void addTraces(Model model, List<TraceSummary> traces) {
        model.addAttribute("traces", traces);
        model.addAttribute("tracesJson", json.writeValueAsString(traces));
    }

    /** The rows of a trace's timeline, for its CSV download: the transaction, its calls, then its error. */
    private static List<Map<String, Object>> timeline(TraceDetails trace) {
        List<Map<String, Object>> rows = new ArrayList<>();
        Integer status = trace.background() ? null : trace.status();
        rows.add(timelineRow("TRANSACTION", trace.method() + " " + trace.route(), 0.0, trace.durationMs(), 1,
                trace.failed() ? 1 : 0, status));
        for (TraceSegment s : trace.segments()) {
            rows.add(timelineRow(s.kind(), s.name(), s.offsetMs(), s.durationMs(), s.count(), s.errors(), s.status()));
        }
        if (trace.errorType() != null) {
            String message = trace.errorMessage() == null ? "" : ": " + trace.errorMessage();
            rows.add(timelineRow("ERROR", trace.errorType() + message, null, null, 1, 1, null));
        }
        return rows;
    }

    private static Map<String, Object> timelineRow(String kind, String name, Double startsAtMs, Double durationMs,
                                                   long calls, long failed, Integer status) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("kind", kind);
        row.put("name", name);
        row.put("startsAtMs", startsAtMs);
        row.put("durationMs", durationMs);
        row.put("calls", calls);
        row.put("failed", failed);
        row.put("status", status);
        return row;
    }
}
