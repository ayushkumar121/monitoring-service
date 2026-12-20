package com.ayush.monitoring.demo.server.admin;

import java.time.LocalDateTime;
import java.util.List;

/** A user as shown on the admin pages. */
public record UserView(long id, String name, String email, boolean serviceAccount, LocalDateTime createdAt,
                       List<Membership> memberships) {

    public record Membership(long namespaceId, String namespace, String role) {}
}
