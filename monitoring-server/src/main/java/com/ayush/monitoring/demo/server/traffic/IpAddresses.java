package com.ayush.monitoring.demo.server.traffic;

import java.util.regex.Pattern;

public final class IpAddresses {

    private static final Pattern ADDRESS =
            Pattern.compile("\\d{1,3}(\\.\\d{1,3}){3}|[0-9a-f]{0,4}(:[0-9a-f]{0,4}){2,7}");

    private IpAddresses() {}

    static boolean isAddress(String text) {
        return ADDRESS.matcher(text).matches();
    }

    /** Agents send (other) once there are too many addresses, and (unknown) if there is none. */
    public static boolean isValid(String text) {
        return text.equals("(other)") || text.equals("(unknown)") || isAddress(text);
    }
}
