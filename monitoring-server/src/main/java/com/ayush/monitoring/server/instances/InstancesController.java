package com.ayush.monitoring.server.instances;

import com.ayush.monitoring.server.apm.EndpointRepository;
import com.ayush.monitoring.server.apm.JvmRepository;
import com.ayush.monitoring.server.service.ServiceRepository;
import com.ayush.monitoring.server.web.NotFoundException;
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

/** The running copies of a service. */
@Controller
@RequestMapping("/dashboard/services/{id}/instances")
@RequiredArgsConstructor
public class InstancesController {

    private final ServiceRepository services;
    private final InstanceRepository instances;
    private final EndpointRepository endpoints;
    private final JvmRepository jvm;
    private final JsonMapper json;

    @GetMapping
    public String getInstances(@PathVariable("id") long id, TimeRange range, Principal principal, Model model) {
        model.addAttribute("service", services.getForUser(principal.getName(), id));
        model.addAttribute("instances", instances.findAll(id, range));
        return "instances";
    }

    /** One instance's details and charts. A full page, or just its panel when opened in the side panel. */
    @GetMapping("/details")
    public String getInstance(@PathVariable("id") long id,
                              @RequestParam("instance") String instance,
                              TimeRange range,
                              Principal principal,
                              Model model) {
        model.addAttribute("service", services.getForUser(principal.getName(), id));
        model.addAttribute("instance", instances.find(id, instance, range).orElseThrow(NotFoundException::new));
        model.addAttribute("latencyPoints", json.writeValueAsString(endpoints.findInstancePoints(id, instance, range)));
        model.addAttribute("jvmPoints", json.writeValueAsString(jvm.findPoints(id, instance, range)));
        return "instance-details";
    }
}
