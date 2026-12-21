package com.ayush.monitoring.demo.orders;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** A background transaction: shows as JOB OrderReportJob.report on the dashboard. */
@Component
public class OrderReportJob {

    private static final Logger log = LoggerFactory.getLogger(OrderReportJob.class);

    private final JdbcClient jdbc;

    public OrderReportJob(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Scheduled(fixedDelay = 30_000, initialDelay = 5_000)
    public void report() {
        long orders = jdbc.sql("SELECT COUNT(*) FROM demo_orders").query(Long.class).single();
        long revenue = jdbc.sql("SELECT COALESCE(SUM(price), 0) FROM demo_order_items").query(Long.class).single();
        log.info("{} orders, {} in revenue", orders, revenue);
    }
}
