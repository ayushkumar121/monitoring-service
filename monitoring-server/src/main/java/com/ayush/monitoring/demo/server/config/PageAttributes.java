package com.ayush.monitoring.demo.server.config;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/** What the sidebar needs on every page. */
@ControllerAdvice(annotations = Controller.class)
public class PageAttributes {

    @ModelAttribute("serviceAccount")
    public boolean isServiceAccount(HttpServletRequest request) {
        return request.isUserInRole(SecurityConfig.SERVICE_ACCOUNT);
    }
}
