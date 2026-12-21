package com.ayush.monitoring.server.traffic;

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
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Controller
@RequestMapping("/dashboard/services/{id}/traffic")
@RequiredArgsConstructor
public class TrafficController {

    private final ServiceRepository services;
    private final TrafficSummaryService summaries;
    private final TrafficRepository traffic;
    private final JsonMapper json;

    @GetMapping
    public String getTraffic(@PathVariable("id") long id, TimeRange range, Principal principal, Model model) {
        model.addAttribute("service", services.getForUser(principal.getName(), id));
        TimeRange sent = range.forTraffic();
        Map<TrafficKind, List<TrafficRow>> rows = new EnumMap<>(TrafficKind.class);
        for (TrafficKind kind : TrafficKind.values()) {
            rows.put(kind, traffic.findRows(id, kind, sent, Tables.TOP));
        }
        model.addAttribute("cards", summaries.findCards(id, sent));
        model.addAttribute("summaryPoints", json.writeValueAsString(summaries.findPoints(id, sent)));
        model.addAttribute("rows", rows);
        return "traffic";
    }

    /** All countries, IP addresses and so on. */
    @GetMapping("/{kind}")
    public String getTrafficRows(@PathVariable("id") long id,
                                 @PathVariable("kind") String path,
                                 TimeRange range,
                                 Principal principal,
                                 Model model) {
        model.addAttribute("service", services.getForUser(principal.getName(), id));
        TrafficKind kind = findKind(path);
        model.addAttribute("kind", kind);
        Tables.addRows(model, json, traffic.findRows(id, kind, range.forTraffic(), Tables.ALL));
        return "traffic-rows";
    }

    /** A single country, IP address and so on. A full page, or just its charts when opened in the side panel. */
    @GetMapping("/{kind}/details")
    public String getTrafficDetails(@PathVariable("id") long id,
                                    @PathVariable("kind") String path,
                                    @RequestParam("value") String value,
                                    TimeRange range,
                                    Principal principal,
                                    Model model) {
        model.addAttribute("service", services.getForUser(principal.getName(), id));
        TrafficKind kind = findKind(path);
        model.addAttribute("kind", kind);
        model.addAttribute("name", kind.label(value));
        model.addAttribute("points", json.writeValueAsString(traffic.findPoints(id, kind, value, range.forTraffic())));
        return "traffic-details";
    }

    private static TrafficKind findKind(String path) {
        return TrafficKind.find(path).orElseThrow(NotFoundException::new);
    }
}
