package com.ayush.monitoring.demo.server.dashboard.repository;

import java.time.LocalDateTime;

/**
 * A service as shown on the dashboard.
 *
 * @param lastSeenAt when an agent last sent data, or null if none has yet
 * @param active     whether an agent sent data within the last minute
 * @param admin      whether the user is an admin of its namespace
 */
public record ServiceView(long id, String name, String namespace, LocalDateTime registeredAt,
                          LocalDateTime lastSeenAt, boolean active, boolean admin) {

    public String fullName() {
        return namespace + "/" + name;
    }
}
