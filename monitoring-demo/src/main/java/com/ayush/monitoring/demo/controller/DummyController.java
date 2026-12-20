package com.ayush.monitoring.demo.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/** Endpoints with predictable behaviour, for checking what the agent collects. */
@RestController
@RequestMapping("/dummy")
public class DummyController {

    private static final Logger log = LoggerFactory.getLogger(DummyController.class);

    private final JdbcClient jdbc;

    public DummyController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Fast. The path variable checks that /dummy/hello/a and /dummy/hello/b count as one endpoint. */
    @GetMapping("/hello/{name}")
    public Map<String, String> hello(@PathVariable("name") String name) {
        return Map.of("message", "Hello " + name);
    }

    /** Takes 200-1000 ms. */
    @GetMapping("/slow")
    public Map<String, Long> slow() throws InterruptedException {
        long sleepMs = ThreadLocalRandom.current().nextLong(200, 1001);
        Thread.sleep(sleepMs);
        return Map.of("sleptMs", sleepMs);
    }

    /** Always returns a 500. */
    @GetMapping("/fail")
    public void fail() {
        throw new IllegalStateException("Dummy failure");
    }

    /** Writes a log line at each level. DEBUG is off in Spring Boot unless the app turns it on. */
    @GetMapping("/log")
    public Map<String, String> log() {
        log.debug("Dummy debug line");
        log.info("Dummy info line");
        log.warn("Dummy warning, with password=hidden");
        log.error("Dummy error", new IllegalStateException("Something to log"));
        return Map.of("message", "Logged");
    }

    /** Runs a fast query. */
    @GetMapping("/db")
    public Map<String, Long> db() {
        return Map.of("tables", jdbc.sql("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = ?")
                .param("monitoring_demo")
                .query(Long.class)
                .single());
    }

    /** Runs a query that takes 300 ms. */
    @GetMapping("/db/slow")
    public Map<String, Integer> slowDb() {
        return Map.of("result", jdbc.sql("SELECT SLEEP(0.3)").query(Integer.class).single());
    }

    /** Runs a query that fails, and so returns a 500. */
    @GetMapping("/db/fail")
    public void failDb() {
        jdbc.sql("SELECT * FROM missing_table").query().listOfRows();
    }
}
