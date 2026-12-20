package com.ayush.monitoring.demo.server.admin;

/** A namespace as shown on the admin pages. */
public record NamespaceSummary(long id, String name, long services, long members) {}
