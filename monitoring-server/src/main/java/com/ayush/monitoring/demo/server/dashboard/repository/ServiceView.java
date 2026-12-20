package com.ayush.monitoring.demo.server.dashboard.repository;

import java.time.LocalDateTime;

/**
 * A service as shown on the dashboard.
 *
 * @param admin whether the user is an admin of its namespace
 */
public record ServiceView(long id, String name, String namespace, LocalDateTime registeredAt, boolean admin) {

    public String fullName() {
        return namespace + "/" + name;
    }
}
