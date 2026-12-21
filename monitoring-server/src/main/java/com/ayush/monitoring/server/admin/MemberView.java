package com.ayush.monitoring.server.admin;

/** A user in a namespace. */
public record MemberView(long userId, String name, String email, String role) {}
