package com.ayush.monitoring.demo.orders;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class OrderService {

    private final JdbcClient jdbc;

    public OrderService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Loads each item with its own query, as a lazy-loading ORM might. */
    public Map<String, Object> find(long id) throws InterruptedException {
        Map<String, Object> order = loadOrder(id);
        List<Long> itemIds = jdbc.sql("SELECT id FROM demo_order_items WHERE order_id = ? ORDER BY id")
                .param(id)
                .query(Long.class)
                .list();
        List<Map<String, Object>> items = new ArrayList<>();
        for (long itemId : itemIds) {
            items.add(jdbc.sql("SELECT * FROM demo_order_items WHERE id = ?")
                    .param(itemId)
                    .query()
                    .singleRow());
        }
        return summarize(order, items);
    }

    public Map<String, Object> findWithOneQuery(long id) throws InterruptedException {
        Map<String, Object> order = loadOrder(id);
        List<Map<String, Object>> items = jdbc.sql("SELECT * FROM demo_order_items WHERE order_id = ? ORDER BY id")
                .param(id)
                .query()
                .listOfRows();
        return summarize(order, items);
    }

    private Map<String, Object> loadOrder(long id) {
        return jdbc.sql("SELECT * FROM demo_orders WHERE id = ?")
                .param(id)
                .query()
                .listOfRows()
                .stream()
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no order " + id));
    }

    /** Takes a little time outside the database, so the trace shows it. Fails for an order without a customer. */
    private Map<String, Object> summarize(Map<String, Object> order, List<Map<String, Object>> items)
            throws InterruptedException {
        Thread.sleep(30);
        String customer = (String) order.get("customer");
        long total = items.stream().mapToLong(item -> ((Number) item.get("price")).longValue()).sum();
        return Map.of(
                "id", order.get("id"),
                "customer", customer.toUpperCase(Locale.ROOT),
                "items", items.size(),
                "total", total);
    }
}
