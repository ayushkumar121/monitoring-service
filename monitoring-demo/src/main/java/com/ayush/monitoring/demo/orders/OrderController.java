package com.ayush.monitoring.demo.orders;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Shows what a transaction's trace looks like:
 * <ul>
 *     <li>GET /orders/1 loads an order and then its 12 items one query at a time, an N+1 problem</li>
 *     <li>GET /orders/2 does the same with 3 items</li>
 *     <li>GET /orders/3 fails with a NullPointerException in OrderService, since it has no customer</li>
 *     <li>GET /orders/1/fixed loads the same items with a single query</li>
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
}
