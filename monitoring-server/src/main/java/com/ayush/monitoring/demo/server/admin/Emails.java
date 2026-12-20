package com.ayush.monitoring.demo.server.admin;

final class Emails {

    private static final int MAX_LENGTH = 255;

    private Emails() {}

    /** Only catches mistakes. Whether the address exists doesn't matter, since no email is sent. */
    static boolean isValid(String email) {
        return email.length() <= MAX_LENGTH && email.matches("[^\\s@]+@[^\\s@]+");
    }
}
