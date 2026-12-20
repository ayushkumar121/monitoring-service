package com.ayush.monitoring.demo.server.traffic;

/**
 * One row of a traffic table.
 *
 * @param value        as stored, for links
 * @param country      code, empty if unknown. Only for IP addresses
 * @param sharePercent of all requests
 * @param errorPercent how many of its requests got a 4xx or 5xx response
 */
public record TrafficRow(String name, String value, String country, long requests,
                         double sharePercent, double errorPercent) {

    public String countryName() {
        return TrafficKind.COUNTRIES.label(country);
    }
}
