package com.ayush.monitoring.demo.server.api.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/services")
@RequiredArgsConstructor
public class ServicesController {

    private static final int MAX_NAME_LENGTH = 100;

    private final JdbcClient jdbc;

    public record RegisterServiceRequest(String name) {}

    public record RegisterServiceResponse(long id, String name) {}


    @PostMapping("/register")
    public ResponseEntity<RegisterServiceResponse> register(@AuthenticationPrincipal Long namespaceId,
                                                            @RequestBody RegisterServiceRequest request) {
        String name = request.name() == null ? "" : request.name().strip();
        if (name.isEmpty() || name.length() > MAX_NAME_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "name must be 1-100 characters");
        }

        jdbc.sql("INSERT INTO services (namespace_id, name) VALUES (?, ?) ON DUPLICATE KEY UPDATE id = id")
                .param(namespaceId)
                .param(name)
                .update();

        // Also tells the agent the log level set on the dashboard.
        return jdbc.sql("SELECT id, log_level FROM services WHERE namespace_id = ? AND name = ?")
                .param(namespaceId)
                .param(name)
                .query((rs, rowNum) -> ResponseEntity.ok()
                        .header("X-Log-Level", rs.getString("log_level"))
                        .body(new RegisterServiceResponse(rs.getLong("id"), name)))
                .single();
    }
}
