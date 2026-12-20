package com.ayush.monitoring.demo.server.traffic;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/** What traffic can be grouped by. Each has a table on the traffic page. */
@Getter
@RequiredArgsConstructor
public enum TrafficKind {

    COUNTRIES("Countries", "Country", "traffic_ips", "country", "TRUE", "Unknown"),
    IPS("IP addresses", "IP address", "traffic_ips", "ip", "TRUE", "(unknown)"),
    CLIENTS("Browsers and clients", "Client", "traffic_clients", "client", "NOT bot", "Unknown"),
    BOTS("Bots", "Bot", "traffic_clients", "client", "bot", "Unknown"),
    REFERRERS("Referrers", "Came from", "traffic_referrers", "referrer", "TRUE", "Direct or unknown"),
    DEVICES("Devices", "Device", "traffic_clients", "device", "TRUE", "Unknown");

    private final String title;
    private final String columnTitle;
    private final String table;
    private final String column;
    private final String condition;
    private final String emptyLabel;

    /** As used in URLs. */
    public String getPath() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<TrafficKind> find(String path) {
        return Arrays.stream(values()).filter(kind -> kind.getPath().equals(path)).findFirst();
    }

    public String label(String value) {
        if (value.isEmpty()) {
            return emptyLabel;
        }
        return this == COUNTRIES ? countryName(value) : value;
    }

    private static String countryName(String code) {
        return Locale.of("", code).getDisplayCountry(Locale.ENGLISH);
    }
}
