package com.ayush.monitoring.demo.server.traffic;

/** The whole service in one period. */
record TrafficTotals(long requests, long bots, long uniqueIps, long countries) {

    static final TrafficTotals NONE = new TrafficTotals(0, 0, 0, 0);

    Double botPercent() {
        return requests == 0 ? null : 100.0 * bots / requests;
    }
}
