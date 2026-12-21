package com.ayush.monitoring.server.service;

import com.ayush.monitoring.server.logs.LogLevel;
import com.ayush.monitoring.server.web.NotFoundException;
import com.ayush.monitoring.server.web.TimeRange;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import java.security.Principal;

/** The list of services, and each one's settings. */
@Controller
@RequestMapping("/dashboard")
@RequiredArgsConstructor
public class ServicesController {

    private final ServiceRepository services;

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
    public String getService(TimeRange range) {
        return "redirect:/dashboard/services/{id}/apm?" + range.query();
    }

    @GetMapping("/services/{id}/settings")
    public String getSettings(@PathVariable("id") long id,
                              @RequestParam(name = "saved", required = false) String saved,
                              @RequestParam(name = "active", required = false) String active,
                              Principal principal,
                              Model model) {
        model.addAttribute("service", services.getForUser(principal.getName(), id));
        model.addAttribute("retention", services.findRetention(id));
        model.addAttribute("logLevel", services.findLogLevel(id));
        model.addAttribute("logLevels", LogLevel.values());
        model.addAttribute("maxDays", Retention.MAX_DAYS);
        model.addAttribute("saved", saved != null);
        model.addAttribute("stillActive", active != null);
        return "service-settings";
    }

    @PostMapping("/services/{id}/settings")
    public String saveSettings(@PathVariable("id") long id,
                               @RequestParam("apmDays") int apmDays,
                               @RequestParam("trafficDays") int trafficDays,
                               @RequestParam("logDays") int logDays,
                               @RequestParam("logLevel") LogLevel logLevel,
                               TimeRange range,
                               Principal principal) {
        Retention retention = new Retention(apmDays, trafficDays, logDays);
        if (!retention.isValid()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "days must be 1-" + Retention.MAX_DAYS);
        }
        if (!services.updateSettings(principal.getName(), id, retention, logLevel)) {
            throw new NotFoundException();
        }
        return "redirect:/dashboard/services/{id}/settings?saved&" + range.query();
    }

    @PostMapping("/services/{id}/delete")
    public String deleteService(@PathVariable("id") long id, TimeRange range, Principal principal) {
        ServiceView service = services.getForUser(principal.getName(), id);
        if (!service.admin()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        if (!services.delete(principal.getName(), id)) {
            // The agent started sending again since the page was loaded.
            return "redirect:/dashboard/services/{id}/settings?active&" + range.query();
        }
        return "redirect:/dashboard/services?deleted";
    }
}
