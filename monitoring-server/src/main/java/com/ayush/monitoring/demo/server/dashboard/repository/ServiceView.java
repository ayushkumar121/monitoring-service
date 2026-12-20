package com.ayush.monitoring.demo.server.dashboard.repository;

import java.time.LocalDateTime;

/** A service as shown on the dashboard. */
public record ServiceView(long id, String name, String namespace, LocalDateTime registeredAt) {

    public String fullName() {
        return namespace + "/" + name;
    }
}
