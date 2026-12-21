package com.ayush.monitoring.demo.server.dashboard.controller;

import com.ayush.monitoring.demo.server.dashboard.repository.ServiceView;
import com.ayush.monitoring.demo.server.dashboard.repository.ServiceViewRepository;
import com.ayush.monitoring.demo.server.logs.LogLevel;
import com.ayush.monitoring.demo.server.metrics.ErrorDetails;
import com.ayush.monitoring.demo.server.metrics.ErrorRepository;
import com.ayush.monitoring.demo.server.metrics.JvmMetricsRepository;
import com.ayush.monitoring.demo.server.metrics.JvmPoint;
import com.ayush.monitoring.demo.server.metrics.MetricsRepository;
import com.ayush.monitoring.demo.server.metrics.QueryMetricsRepository;
import com.ayush.monitoring.demo.server.metrics.SummaryService;
import com.ayush.monitoring.demo.server.metrics.TimeRange;
import com.ayush.monitoring.demo.server.metrics.TraceDetails;
import com.ayush.monitoring.demo.server.metrics.TraceSegment;
import com.ayush.monitoring.demo.server.metrics.TraceSummary;
import com.ayush.monitoring.demo.server.metrics.TransactionRepository;
import com.ayush.monitoring.demo.server.retention.Retention;
import com.ayush.monitoring.demo.server.retention.RetentionRepository;
import com.ayush.monitoring.demo.server.traffic.TrafficKind;
import com.ayush.monitoring.demo.server.traffic.TrafficRepository;
import com.ayush.monitoring.demo.server.traffic.TrafficRow;
import com.ayush.monitoring.demo.server.traffic.TrafficSummaryService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.security.Principal;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Controller
@RequestMapping("/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    /** How many rows each table on the APM and traffic pages shows. */
    private static final int TOP = 5;

    /** The most that the pages listing all of them show. Agents also stop at 1,000 of each at a time. */
    private static final int ALL = 1_000;

    /** How many traces a transaction's or an error's page lists. */
    private static final int TRACES = 10;

    private final ServiceViewRepository services;
    private final SummaryService summaries;
    private final MetricsRepository metrics;
    private final QueryMetricsRepository queryMetrics;
    private final ErrorRepository errors;
    private final JvmMetricsRepository jvmMetrics;
    private final TrafficSummaryService trafficSummaries;
    private final TrafficRepository traffic;
    private final TransactionRepository transactions;
    private final RetentionRepository retentions;
    private final JsonMapper json;

    /** Available to every page here, from the parameters set by the time-range-input component. */
    @ModelAttribute("range")
    public TimeRange range(@RequestParam(name = "minutes", required = false) Integer minutes,
                           @RequestParam(name = "from", required = false) Long from,
                           @RequestParam(name = "to", required = false) Long to) {
        try {
            return TimeRange.of(minutes, from, to);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    @GetMapping
    public String getHome(@ModelAttribute("serviceAccount") boolean serviceAccount) {
        return "redirect:/dashboard/" + (serviceAccount ? "admin/users" : "services");
    }

    @GetMapping("/services")
    public String getServices(@RequestParam(name = "deleted", required = false) String deleted,
                              Principal principal,
                              Model model) {
        model.addAttribute("services", services.findAllForUser(principal.getName()));
        model.addAttribute("deleted", deleted != null);
        return "services";
    }

    @GetMapping("/services/{id}")
    public String getService(@ModelAttribute(name = "range", binding = false) TimeRange range) {
        return "redirect:/dashboard/services/{id}/apm?" + range.query();
    }

    @GetMapping("/services/{id}/apm")
    public String getApm(@PathVariable("id") long id,
                         @ModelAttribute(name = "range", binding = false) TimeRange range,
                         Principal principal,
                         Model model) {
        model.addAttribute("service", findService(id, principal));
        List<JvmPoint> jvm = jvmMetrics.findPoints(id, range);
        model.addAttribute("cards", summaries.findCards(id, range));
        model.addAttribute("summaryPoints", json.writeValueAsString(summaries.findPoints(id, range)));
        model.addAttribute("endpoints", metrics.findSummaries(id, range, TOP));
        model.addAttribute("queries", queryMetrics.findSummaries(id, range, TOP));
        model.addAttribute("errors", errors.findSummaries(id, range, TOP));
        model.addAttribute("hasJvm", jvm.stream().anyMatch(p -> p.heapUsedMb() != null));
        model.addAttribute("jvmPoints", json.writeValueAsString(jvm));
        return "service-details";
    }

    @GetMapping("/services/{id}/traffic")
    public String getTraffic(@PathVariable("id") long id,
                             @ModelAttribute(name = "range", binding = false) TimeRange range,
                             Principal principal,
                             Model model) {
        model.addAttribute("service", findService(id, principal));
        TimeRange sent = range.forTraffic();
        Map<TrafficKind, List<TrafficRow>> rows = new EnumMap<>(TrafficKind.class);
        for (TrafficKind kind : TrafficKind.values()) {
            rows.put(kind, traffic.findRows(id, kind, sent, TOP));
        }
        model.addAttribute("cards", trafficSummaries.findCards(id, sent));
        model.addAttribute("summaryPoints", json.writeValueAsString(trafficSummaries.findPoints(id, sent)));
        model.addAttribute("rows", rows);
        return "traffic";
    }

    /** All countries, IP addresses and so on. */
    @GetMapping("/services/{id}/traffic/{kind}")
    public String getTrafficRows(@PathVariable("id") long id,
                                 @PathVariable("kind") String path,
                                 @ModelAttribute(name = "range", binding = false) TimeRange range,
                                 Principal principal,
                                 Model model) {
        model.addAttribute("service", findService(id, principal));
        TrafficKind kind = findKind(path);
        model.addAttribute("kind", kind);
        addRows(model, traffic.findRows(id, kind, range.forTraffic(), ALL));
        return "traffic-rows";
    }

    /** A single country, IP address and so on. A full page, or just its charts when opened in the side panel. */
    @GetMapping("/services/{id}/traffic/{kind}/details")
    public String getTrafficDetails(@PathVariable("id") long id,
                                    @PathVariable("kind") String path,
                                    @RequestParam("value") String value,
                                    @RequestHeader(name = "X-Panel", defaultValue = "false") boolean inPanel,
                                    @ModelAttribute(name = "range", binding = false) TimeRange range,
                                    Principal principal,
                                    Model model) {
        model.addAttribute("service", findService(id, principal));
        TrafficKind kind = findKind(path);
        model.addAttribute("kind", kind);
        model.addAttribute("name", kind.label(value));
        model.addAttribute("points", json.writeValueAsString(traffic.findPoints(id, kind, value, range.forTraffic())));
        return inPanel ? "traffic-details :: panel" : "traffic-details";
    }

    /** Requests, and runs of scheduled and async methods. */
    @GetMapping("/services/{id}/transactions")
    public String getTransactions(@PathVariable("id") long id,
                                  @ModelAttribute(name = "range", binding = false) TimeRange range,
                                  Principal principal,
                                  Model model) {
        model.addAttribute("service", findService(id, principal));
        addRows(model, metrics.findSummaries(id, range, ALL));
        return "transactions";
    }

    /** The page's old address, before transactions replaced endpoints. */
    @GetMapping("/services/{id}/endpoints")
    public String getEndpoints(@ModelAttribute(name = "range", binding = false) TimeRange range) {
        return "redirect:/dashboard/services/{id}/transactions?" + range.query();
    }

    @GetMapping("/services/{id}/queries")
    public String getQueries(@PathVariable("id") long id,
                             @ModelAttribute(name = "range", binding = false) TimeRange range,
                             Principal principal,
                             Model model) {
        model.addAttribute("service", findService(id, principal));
        addRows(model, queryMetrics.findSummaries(id, range, ALL));
        return "queries";
    }

    @GetMapping("/services/{id}/errors")
    public String getErrors(@PathVariable("id") long id,
                            @ModelAttribute(name = "range", binding = false) TimeRange range,
                            Principal principal,
                            Model model) {
        model.addAttribute("service", findService(id, principal));
        addRows(model, errors.findSummaries(id, range, ALL));
        return "errors";
    }

    /** A full page, or just its charts and slowest traces when opened in the side panel. */
    @GetMapping({"/services/{id}/transaction", "/services/{id}/endpoint"})
    public String getTransaction(@PathVariable("id") long id,
                              @RequestParam("method") String method,
                              @RequestParam("route") String route,
                              @RequestHeader(name = "X-Panel", defaultValue = "false") boolean inPanel,
                              @ModelAttribute(name = "range", binding = false) TimeRange range,
                              Principal principal,
                              Model model) {
        model.addAttribute("service", findService(id, principal));
        model.addAttribute("method", method);
        model.addAttribute("route", route);
        model.addAttribute("points", json.writeValueAsString(metrics.findPoints(id, method, route, range)));
        addTraces(model, transactions.findSlowest(id, method, route, range, TRACES));
        return inPanel ? "transaction-details :: panel" : "transaction-details";
    }

    /** One transaction kept whole, with its database calls. */
    @GetMapping("/services/{id}/traces/{traceId}")
    public String getTrace(@PathVariable("id") long id,
                           @PathVariable("traceId") String traceId,
                           Principal principal,
                           Model model) {
        model.addAttribute("service", findService(id, principal));
        TraceDetails trace = traceId.matches("[0-9a-f]{32}") ? transactions.find(id, traceId).orElse(null) : null;
        if (trace == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        model.addAttribute("trace", trace);
        model.addAttribute("timelineJson", json.writeValueAsString(timeline(trace)));
        return "trace";
    }

    /** The rows of a trace's timeline, for its CSV download: the transaction, its calls, then its error. */
    private static List<Map<String, Object>> timeline(TraceDetails trace) {
        List<Map<String, Object>> rows = new ArrayList<>();
        rows.add(timelineRow("TRANSACTION", trace.method() + " " + trace.route(), 0.0, trace.durationMs(), 1,
                trace.failed() ? 1 : 0));
        for (TraceSegment s : trace.segments()) {
            rows.add(timelineRow(s.kind(), s.name(), s.offsetMs(), s.durationMs(), s.count(), s.errors()));
        }
        if (trace.errorType() != null) {
            String message = trace.errorMessage() == null ? "" : ": " + trace.errorMessage();
            rows.add(timelineRow("ERROR", trace.errorType() + message, null, null, 1, 1));
        }
        return rows;
    }

    private static Map<String, Object> timelineRow(String kind, String name, Double startsAtMs, Double durationMs,
                                                   long calls, long failed) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("kind", kind);
        row.put("name", name);
        row.put("startsAtMs", startsAtMs);
        row.put("durationMs", durationMs);
        row.put("calls", calls);
        row.put("failed", failed);
        return row;
    }

    /** A table of traces, and the same rows for its CSV download. */
    private void addTraces(Model model, List<TraceSummary> traces) {
        model.addAttribute("traces", traces);
        model.addAttribute("tracesJson", json.writeValueAsString(traces));
    }

    /** A full page, or just its charts when opened in the side panel. */
    @GetMapping("/services/{id}/queries/{queryId}")
    public String getQuery(@PathVariable("id") long id,
                           @PathVariable("queryId") long queryId,
                           @RequestHeader(name = "X-Panel", defaultValue = "false") boolean inPanel,
                           @ModelAttribute(name = "range", binding = false) TimeRange range,
                           Principal principal,
                           Model model) {
        model.addAttribute("service", findService(id, principal));
        model.addAttribute("sql", queryMetrics.findSql(id, queryId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND)));
        model.addAttribute("points", json.writeValueAsString(queryMetrics.findPoints(queryId, range)));
        return inPanel ? "query-details :: panel" : "query-details";
    }

    /** A full page, or just its details when opened in the side panel. */
    @GetMapping("/services/{id}/errors/{errorId}")
    public String getError(@PathVariable("id") long id,
                           @PathVariable("errorId") long errorId,
                           @RequestHeader(name = "X-Panel", defaultValue = "false") boolean inPanel,
                           @ModelAttribute(name = "range", binding = false) TimeRange range,
                           Principal principal,
                           Model model) {
        model.addAttribute("service", findService(id, principal));
        ErrorDetails error = errors.find(id, errorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        model.addAttribute("error", error);
        model.addAttribute("points", json.writeValueAsString(errors.findPoints(errorId, range)));
        addTraces(model, transactions.findWithError(id, error.fingerprint(), range, TRACES));
        return inPanel ? "error-details :: panel" : "error-details";
    }

    @GetMapping("/services/{id}/settings")
    public String getSettings(@PathVariable("id") long id,
                              @RequestParam(name = "saved", required = false) String saved,
                              @RequestParam(name = "active", required = false) String active,
                              Principal principal,
                              Model model) {
        model.addAttribute("service", findService(id, principal));
        model.addAttribute("retention", retentions.find(id));
        model.addAttribute("logLevel", retentions.findLogLevel(id));
        model.addAttribute("logLevels", LogLevel.values());
        model.addAttribute("maxDays", Retention.MAX_DAYS);
        model.addAttribute("saved", saved != null);
        model.addAttribute("stillActive", active != null);
        return "service-settings";
    }

    @PostMapping("/services/{id}/delete")
    public String deleteService(@PathVariable("id") long id,
                                @ModelAttribute(name = "range", binding = false) TimeRange range,
                                Principal principal) {
        ServiceView service = findService(id, principal);
        if (!service.admin()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        if (!services.delete(principal.getName(), id)) {
            // The agent started sending again since the page was loaded.
            return "redirect:/dashboard/services/{id}/settings?active&" + range.query();
        }
        return "redirect:/dashboard/services?deleted";
    }

    @PostMapping("/services/{id}/settings")
    public String saveSettings(@PathVariable("id") long id,
                               @RequestParam("apmDays") int apmDays,
                               @RequestParam("trafficDays") int trafficDays,
                               @RequestParam("logDays") int logDays,
                               @RequestParam("logLevel") LogLevel logLevel,
                               @ModelAttribute(name = "range", binding = false) TimeRange range,
                               Principal principal) {
        Retention retention = new Retention(apmDays, trafficDays, logDays);
        if (!retention.isValid()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "days must be 1-" + Retention.MAX_DAYS);
        }
        if (!retentions.update(principal.getName(), id, retention, logLevel)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return "redirect:/dashboard/services/{id}/settings?saved&" + range.query();
    }

    private void addRows(Model model, List<?> rows) {
        model.addAttribute("rows", rows);
        model.addAttribute("rowsJson", json.writeValueAsString(rows));
        model.addAttribute("limit", ALL);
    }

    private static TrafficKind findKind(String path) {
        return TrafficKind.find(path).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private ServiceView findService(long id, Principal principal) {
        // Same 404 for "doesn't exist" and "not yours", so ids can't be probed.
        return services.findForUser(principal.getName(), id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
