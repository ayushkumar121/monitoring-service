package com.ayush.monitoring.demo.server.retention;

/** How many days a service keeps its data. */
public record Retention(int apmDays, int trafficDays, int logDays) {

    public static final int MAX_DAYS = 3_650;

    public boolean isValid() {
        return isValid(apmDays) && isValid(trafficDays) && isValid(logDays);
    }

    private static boolean isValid(int days) {
        return days >= 1 && days <= MAX_DAYS;
    }
}
