package com.ayush.monitoring.demo.server.logs;

import com.ayush.monitoring.demo.server.dashboard.repository.ServiceView;
import com.ayush.monitoring.demo.server.dashboard.repository.ServiceViewRepository;
import com.ayush.monitoring.demo.server.metrics.TimeRange;
import jakarta.servlet.http.HttpServletResponse;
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

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.List;

@Controller
@RequestMapping("/dashboard/services/{id}/logs")
@RequiredArgsConstructor
public class LogsController {

    private static final int PAGE_SIZE = 100;

    private final ServiceViewRepository services;
    private final LogRepository logs;

    /** From the parameters set by the time-range-input component. */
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

    @ModelAttribute("filter")
    public LogFilter filter(@RequestParam(name = "level", required = false) LogLevel level,
                            @RequestParam(name = "text", required = false) String text,
                            @RequestParam(name = "before", required = false) String before) {
        try {
            return LogFilter.of(level, text, before);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    @ModelAttribute("service")
    public ServiceView service(@PathVariable("id") long id, Principal principal) {
        // Same 404 for "doesn't exist" and "not yours", so ids can't be probed.
        return services.findForUser(principal.getName(), id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @GetMapping
    public String getLogs(@PathVariable("id") long id,
                          @ModelAttribute(name = "range", binding = false) TimeRange range,
                          @ModelAttribute(name = "filter", binding = false) LogFilter filter,
                          Model model) {
        List<LogLine> found = logs.find(id, range, filter, PAGE_SIZE + 1);
        boolean hasMore = found.size() > PAGE_SIZE;
        List<LogLine> lines = hasMore ? found.subList(0, PAGE_SIZE) : found;
        model.addAttribute("lines", lines);
        model.addAttribute("older", hasMore ? lines.getLast().position() : null);
        model.addAttribute("levels", List.of(LogLevel.DEBUG, LogLevel.INFO, LogLevel.WARN, LogLevel.ERROR));
        return "logs";
    }

    /** A full page, or just its details when opened in the side panel. */
    @GetMapping("/{logId}")
    public String getLog(@PathVariable("id") long id,
                         @PathVariable("logId") long logId,
                         @RequestHeader(name = "X-Panel", defaultValue = "false") boolean inPanel,
                         Model model) {
        model.addAttribute("line", logs.find(id, logId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND)));
        return inPanel ? "log-details :: panel" : "log-details";
    }

    /** Everything that matches, not only one page. */
    @GetMapping("/download")
    public void download(@PathVariable("id") long id,
                         @ModelAttribute(name = "range", binding = false) TimeRange range,
                         @ModelAttribute(name = "filter", binding = false) LogFilter filter,
                         @ModelAttribute(name = "service", binding = false) ServiceView service,
                         HttpServletResponse response) throws IOException {
        response.setContentType("text/csv");
        response.setCharacterEncoding(StandardCharsets.UTF_8);
        response.setHeader("Content-Disposition",
                "attachment; filename=\"%s-logs.csv\"".formatted(service.fullName().replaceAll("[^A-Za-z0-9]+", "-")));
        PrintWriter out = response.getWriter();
        LogCsv.writeHeader(out);
        logs.forEach(id, range, filter, line -> LogCsv.write(line, out));
    }
}
