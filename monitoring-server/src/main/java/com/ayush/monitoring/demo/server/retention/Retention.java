package com.ayush.monitoring.demo.server.retention;

/** How many days a service keeps its data. */
public record Retention(int apmDays, int trafficDays) {

    public static final int MAX_DAYS = 3_650;

    public boolean isValid() {
        return apmDays >= 1 && apmDays <= MAX_DAYS && trafficDays >= 1 && trafficDays <= MAX_DAYS;
    }
}
