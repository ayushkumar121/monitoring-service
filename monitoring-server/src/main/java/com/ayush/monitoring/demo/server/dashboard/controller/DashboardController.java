package com.ayush.monitoring.demo.server.dashboard.controller;

import com.ayush.monitoring.demo.server.dashboard.repository.ServiceView;
import com.ayush.monitoring.demo.server.dashboard.repository.ServiceViewRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.server.ResponseStatusException;

import java.security.Principal;

@Controller
@RequestMapping("/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final ServiceViewRepository services;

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
    public String getService(@PathVariable("id") long id, Principal principal, Model model) {
        // Same 404 for "doesn't exist" and "not yours", so ids can't be probed.
        ServiceView service = services.findForUser(principal.getName(), id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        model.addAttribute("service", service);
        return "service-details";
    }
}
