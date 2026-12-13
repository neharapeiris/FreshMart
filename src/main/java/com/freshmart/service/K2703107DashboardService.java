package com.freshmart.service;

import com.freshmart.config.K2703107DatabaseConfig;
import com.freshmart.model.K2703107Order;
import com.freshmart.model.K2703107OrderStatus;
import com.freshmart.model.K2703107Product;
import com.freshmart.model.K2703107ProductCategory;
import com.freshmart.model.K2703107StockStatus;
import com.freshmart.model.K2703107DashboardOverview;
import com.freshmart.model.K2703107DashboardRecentOrder;
import com.freshmart.repository.K2703107CustomerRepository;
import com.freshmart.repository.K2703107InvoiceRepository;
import com.freshmart.repository.K2703107OrderRepository;
import com.freshmart.repository.K2703107ProductRepository;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Builds dashboard summaries from the existing database repositories. */
public final class K2703107DashboardService implements AutoCloseable {
    private static final int RECENT_ORDER_LIMIT = 5;

    private final Connection connection;
    private final K2703107ProductRepository products;
    private final K2703107CustomerRepository customers;
    private final K2703107OrderRepository orders;
    private final K2703107InvoiceRepository invoices;

    public K2703107DashboardService() throws SQLException {
        this(K2703107DatabaseConfig.getConnection());
    }

    /** Repositories share the supplied connection so dashboard data uses one database source. */
    public K2703107DashboardService(Connection connection) {
        this.connection = Objects.requireNonNull(connection, "Connection is required.");
        this.products = new K2703107ProductRepository(connection);
        this.customers = new K2703107CustomerRepository(connection);
        this.orders = new K2703107OrderRepository(connection);
        this.invoices = new K2703107InvoiceRepository(connection);
    }

    public K2703107DashboardOverview getOverview() throws SQLException {
        List<K2703107Product> allProducts = products.findAll();
        List<K2703107Order> allOrders = orders.listAllOrders();

        Map<K2703107ProductCategory, Long> categoryCounts = new EnumMap<>(
                K2703107ProductCategory.class);
        for (K2703107ProductCategory category : K2703107ProductCategory.values()) {
            categoryCounts.put(category, 0L);
        }
        Map<K2703107StockStatus, Long> stockCounts = new EnumMap<>(
                K2703107StockStatus.class);
        for (K2703107StockStatus status : K2703107StockStatus.values()) {
            stockCounts.put(status, 0L);
        }

        long inventoryQuantity = 0;
        for (K2703107Product product : allProducts) {
            categoryCounts.compute(product.category(), (category, count) -> count + 1);
            stockCounts.compute(product.stockStatus(), (status, count) -> count + 1);
            inventoryQuantity += product.stockQuantity();
        }

        Map<K2703107OrderStatus, Long> orderCounts = new EnumMap<>(
                K2703107OrderStatus.class);
        for (K2703107OrderStatus status : K2703107OrderStatus.values()) {
            orderCounts.put(status, 0L);
        }
        for (K2703107Order order : allOrders) {
            orderCounts.compute(order.status(), (status, count) -> count + 1);
        }

        List<K2703107DashboardRecentOrder> recentOrders = new ArrayList<>();
        for (K2703107Order order : allOrders.stream().limit(RECENT_ORDER_LIMIT).toList()) {
            var invoice = invoices.findByOrderId(order.orderId());
            recentOrders.add(new K2703107DashboardRecentOrder(
                    order.orderId(),
                    order.customer().fullName(),
                    order.orderDate().toString(),
                    order.status(),
                    invoice.map(value -> value.finalAmount().toPlainString()).orElse(""),
                    invoice.isPresent()));
        }

        return new K2703107DashboardOverview(
                allProducts.size(),
                customers.listCustomers().size(),
                allOrders.size(),
                inventoryQuantity,
                categoryCounts,
                stockCounts,
                orderCounts,
                recentOrders);
    }

    @Override
    public void close() throws SQLException {
        connection.close();
    }
}
