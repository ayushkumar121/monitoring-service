package com.ayush.monitoring.demo.orders;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Shows what a transaction's trace looks like:
 * <ul>
 *     <li>GET /orders/1 loads an order and then its 12 items one query at a time, an N+1 problem</li>
 *     <li>GET /orders/2 does the same with 3 items</li>
 *     <li>GET /orders/3 fails with a NullPointerException in OrderService, since it has no customer</li>
 *     <li>GET /orders/1/fixed loads the same items with a single query</li>
 *     <li>Each of them also calls GET /orders/{id}/payment over HTTP, which fails for order 2</li>
 * </ul>
 * OrderReportJob adds a background transaction every 30 seconds.
 */
@RestController
@RequestMapping("/orders")
public class OrderController {

    private final OrderService orders;

    public OrderController(OrderService orders) {
        this.orders = orders;
    }

    @GetMapping("/{id}")
    public Map<String, Object> get(@PathVariable("id") long id) throws InterruptedException {
        return orders.find(id);
    }

    @GetMapping("/{id}/fixed")
    public Map<String, Object> getFixed(@PathVariable("id") long id) throws InterruptedException {
        return orders.findWithOneQuery(id);
    }

    /**
     * Stands in for another company's payment API, which OrderService calls over HTTP so that traces
     * show an outgoing call. Takes 40-80 ms, and is unavailable for order 2.
     */
    @GetMapping("/{id}/payment")
    public Map<String, String> getPayment(@PathVariable("id") long id) throws InterruptedException {
        Thread.sleep(ThreadLocalRandom.current().nextLong(40, 81));
        if (id == 2) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "payments are down");
        }
        return Map.of("status", "PAID");
    }
}
