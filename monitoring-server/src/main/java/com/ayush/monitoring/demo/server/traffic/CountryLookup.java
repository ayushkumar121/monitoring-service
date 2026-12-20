package com.ayush.monitoring.demo.server.traffic;

import com.maxmind.db.Reader;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.util.Map;

/** Finds the country of an IP address in a MaxMind database file, such as GeoLite2-Country.mmdb. */
@Slf4j
@Component
public class CountryLookup {

    static final String UNKNOWN = "";

    private final Reader reader;

    CountryLookup(@Value("${monitoring.traffic.country-database:}") String path) {
        this.reader = open(path);
    }

    private static Reader open(String path) {
        if (path.isBlank()) {
            return null;
        }
        try {
            return new Reader(new File(path));
        } catch (IOException | RuntimeException e) {
            log.warn("Countries will be unknown, since {} can't be read: {}", path, e.toString());
            return null;
        }
    }

    /** The two-letter country code, or {@link #UNKNOWN}. */
    String find(String ip) {
        if (reader == null || !IpAddresses.isAddress(ip)) {
            return UNKNOWN;
        }
        try {
            Map<?, ?> found = reader.get(InetAddress.getByName(ip), Map.class);
            return found != null && found.get("country") instanceof Map<?, ?> country
                    && country.get("iso_code") instanceof String code && code.matches("[A-Z]{2}") ? code : UNKNOWN;
        } catch (IOException e) {
            return UNKNOWN;
        }
    }

    @PreDestroy
    void close() throws IOException {
        if (reader != null) {
            reader.close();
        }
    }
}
