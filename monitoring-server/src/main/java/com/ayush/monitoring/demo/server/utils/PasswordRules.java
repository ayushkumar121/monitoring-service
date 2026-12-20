package com.ayush.monitoring.demo.server.utils;

import java.nio.charset.StandardCharsets;

public final class PasswordRules {

    public static final int MIN_LENGTH = 8;

    /** A limit of bcrypt, in bytes. Letters outside English take more than one. */
    public static final int MAX_BYTES = 72;

    private PasswordRules() {}

    public static boolean isValid(String password) {
        return password.length() >= MIN_LENGTH && password.getBytes(StandardCharsets.UTF_8).length <= MAX_BYTES;
    }
}
