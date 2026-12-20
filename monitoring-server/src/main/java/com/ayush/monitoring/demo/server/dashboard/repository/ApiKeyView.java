package com.ayush.monitoring.demo.server.dashboard.repository;

import java.time.LocalDateTime;

/** An API key as shown on the dashboard. The key itself is never stored, only its hash. */
public record ApiKeyView(long id, String name, String namespace, LocalDateTime createdAt, boolean revoked) {}
