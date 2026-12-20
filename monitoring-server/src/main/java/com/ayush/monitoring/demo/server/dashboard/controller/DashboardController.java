package com.ayush.monitoring.demo.server.dashboard.controller;

import com.ayush.monitoring.demo.server.dashboard.repository.ServiceView;
import com.ayush.monitoring.demo.server.dashboard.repository.ServiceViewRepository;
import com.ayush.monitoring.demo.server.metrics.ErrorDetails;
import com.ayush.monitoring.demo.server.metrics.ErrorRepository;
import com.ayush.monitoring.demo.server.metrics.JvmMetricsRepository;
import com.ayush.monitoring.demo.server.metrics.JvmPoint;
import com.ayush.monitoring.demo.server.metrics.MetricsRepository;
import com.ayush.monitoring.demo.server.metrics.QueryMetricsRepository;
import com.ayush.monitoring.demo.server.metrics.SummaryService;
import com.ayush.monitoring.demo.server.metrics.TimeRange;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.security.Principal;
import java.util.List;

@Controller
@RequestMapping("/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    /** How many endpoints, queries and errors the service page shows. */
    private static final int TOP = 5;

    /** The most that the pages listing all of them show. Agents also stop at 1,000 of each at a time. */
    private static final int ALL = 1_000;

    private final ServiceViewRepository services;
    private final SummaryService summaries;
    private final MetricsRepository metrics;
    private final QueryMetricsRepository queryMetrics;
    private final ErrorRepository errors;
    private final JvmMetricsRepository jvmMetrics;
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
    public String getHome() {
        return "redirect:/dashboard/services";
    }

    @GetMapping("/services")
    public String getServices(Principal principal, Model model) {
        model.addAttribute("services", services.findAllForUser(principal.getName()));
        return "services";
    }

    @GetMapping("/services/{id}")
    public String getService(@PathVariable("id") long id,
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

    @GetMapping("/services/{id}/endpoints")
    public String getEndpoints(@PathVariable("id") long id,
                               @ModelAttribute(name = "range", binding = false) TimeRange range,
                               Principal principal,
                               Model model) {
        model.addAttribute("service", findService(id, principal));
        addRows(model, metrics.findSummaries(id, range, ALL));
        return "endpoints";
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

    /** A full page, or just its charts when opened in the side panel. */
    @GetMapping("/services/{id}/endpoint")
    public String getEndpoint(@PathVariable("id") long id,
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
        return inPanel ? "endpoint-details :: panel" : "endpoint-details";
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
        return inPanel ? "error-details :: panel" : "error-details";
    }

    private void addRows(Model model, List<?> rows) {
        model.addAttribute("rows", rows);
        model.addAttribute("rowsJson", json.writeValueAsString(rows));
        model.addAttribute("limit", ALL);
    }

    private ServiceView findService(long id, Principal principal) {
        // Same 404 for "doesn't exist" and "not yours", so ids can't be probed.
        return services.findForUser(principal.getName(), id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
