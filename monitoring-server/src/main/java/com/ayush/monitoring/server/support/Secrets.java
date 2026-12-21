package com.ayush.monitoring.server.support;

import java.security.SecureRandom;
import java.util.HexFormat;

/** Random values handed out to users. */
public final class Secrets {

    /** Without characters that look alike, such as 0 and O. */
    private static final String PASSWORD_CHARACTERS = "abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int PASSWORD_LENGTH = 20;
    private static final SecureRandom RANDOM = new SecureRandom();

    private Secrets() {}

    public static String password() {
        StringBuilder password = new StringBuilder();
        for (int i = 0; i < PASSWORD_LENGTH; i++) {
            password.append(PASSWORD_CHARACTERS.charAt(RANDOM.nextInt(PASSWORD_CHARACTERS.length())));
        }
        return password.toString();
    }

    public static String apiKey() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return "mon_" + HexFormat.of().formatHex(bytes);
    }
}
