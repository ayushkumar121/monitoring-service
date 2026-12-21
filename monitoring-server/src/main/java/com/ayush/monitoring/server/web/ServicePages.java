package com.ayush.monitoring.server.web;

import com.ayush.monitoring.server.apm.ApmController;
import com.ayush.monitoring.server.instances.InstancesController;
import com.ayush.monitoring.server.logs.LogsController;
import com.ayush.monitoring.server.service.ServicesController;
import com.ayush.monitoring.server.traffic.TrafficController;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/** The service pages' header keeps the time range in its links, so every one of them needs it. */
@ControllerAdvice(assignableTypes = {ServicesController.class, ApmController.class, TrafficController.class,
        InstancesController.class, LogsController.class})
class ServicePages {

    @ModelAttribute("range")
    TimeRange range(TimeRange range) {
        return range;
    }
}
