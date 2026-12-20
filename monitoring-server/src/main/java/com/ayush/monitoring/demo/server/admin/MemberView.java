package com.ayush.monitoring.demo.server.admin;

/** A user in a namespace. */
public record MemberView(long userId, String name, String email, String role) {}
