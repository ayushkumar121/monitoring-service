package com.ayush.monitoring.server.support;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Names that users give to users, namespaces and API keys. */
public final class Names {

    private static final int MAX_LENGTH = 100;

    private Names() {}

    /** The name without surrounding spaces, or 400 if it's empty or too long. */
    public static String valid(String name) {
        String stripped = name.strip();
        if (stripped.isEmpty() || stripped.length() > MAX_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "name must be 1-" + MAX_LENGTH + " characters");
        }
        return stripped;
    }
}
