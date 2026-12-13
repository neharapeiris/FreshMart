package com.freshmart.service;

import com.freshmart.config.K2703107DatabaseConfig;
import com.freshmart.model.K2703107Customer;
import com.freshmart.model.K2703107Order;
import com.freshmart.model.K2703107OrderBuilder;
import com.freshmart.model.K2703107OrderItem;
import com.freshmart.model.K2703107OrderStatus;
import com.freshmart.model.K2703107OrderStatusChangeEvent;
import com.freshmart.observer.K2703107CustomerNotificationObserver;
import com.freshmart.observer.K2703107OrderStatusObserver;
import com.freshmart.observer.K2703107OrderStatusSubject;
import com.freshmart.repository.K2703107CustomerRepository;
import com.freshmart.repository.K2703107InvoiceRepository;
import com.freshmart.repository.K2703107NotificationRepository;
import com.freshmart.repository.K2703107OrderRepository;
import com.freshmart.repository.K2703107ProductRepository;
import com.freshmart.strategy.K2703107PricingBreakdown;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Revalidates, saves, and reserves stock for a built order in one transaction. */
public final class K2703107OrderPlacementService implements AutoCloseable {
    private final Connection connection;
    private final K2703107CustomerRepository customerRepository;
    private final K2703107ProductRepository productRepository;
    private final K2703107ProductCatalogue productCatalogue;
    private final K2703107OrderRepository orderRepository;
    private final K2703107InvoiceRepository invoiceRepository;
    private final K2703107NotificationRepository notificationRepository;
    private final K2703107InvoiceService invoiceService;
    private final K2703107PricingService pricingService;
    private final K2703107OrderStatusSubject statusSubject;
    private final K2703107CustomerNotificationObserver customerNotificationObserver;
    private final Clock clock;

    public K2703107OrderPlacementService() throws SQLException {
        this(K2703107DatabaseConfig.getConnection(), Clock.systemDefaultZone());
    }

    /** All repositories used by this service share and use the supplied connection. */
    public K2703107OrderPlacementService(Connection connection) {
        this(connection, Clock.systemDefaultZone());
    }

    /** Clock injection keeps delivery-date revalidation deterministic in tests. */
    public K2703107OrderPlacementService(Connection connection, Clock clock) {
        this.connection = Objects.requireNonNull(connection, "Connection is required.");
        this.clock = Objects.requireNonNull(clock, "Clock is required.");
        this.customerRepository = new K2703107CustomerRepository(connection);
        this.productRepository = new K2703107ProductRepository(connection);
        this.productCatalogue = new K2703107ProductCatalogue(productRepository);
        this.orderRepository = new K2703107OrderRepository(connection);
        this.invoiceRepository = new K2703107InvoiceRepository(connection);
        this.notificationRepository = new K2703107NotificationRepository(connection);
        this.pricingService = new K2703107PricingService();
        this.invoiceService = new K2703107InvoiceService(pricingService);
        this.statusSubject = new K2703107OrderStatusSubject();
        this.customerNotificationObserver = new K2703107CustomerNotificationObserver();
        this.statusSubject.registerObserver(customerNotificationObserver);
    }

    /** Prices an order using current database product/customer data without reserving stock. */
    public K2703107PricingBreakdown quoteOrder(K2703107Order order) throws SQLException {
        Objects.requireNonNull(order, "Order is required.");
        if (order.isPersisted()) {
            throw new IllegalArgumentException("A persisted order cannot be quoted for placement.");
        }
        if (!connection.getAutoCommit()) {
            throw new SQLException("Order quote requires a connection without an active transaction.");
        }
        return pricingService.calculate(rebuildOrderWithCurrentData(order));
    }

    /**
     * Places a builder-created order, deducting stock and saving order data atomically.
     * Business-rule rejections are IllegalArgumentException or IllegalStateException;
     * database failures are reported as SQLException after rollback is attempted.
     */
    public long placeOrder(K2703107Order order) throws SQLException {
        Objects.requireNonNull(order, "Order is required.");
        if (order.isPersisted()) {
            throw new IllegalArgumentException("Order is already persisted.");
        }
        if (!connection.getAutoCommit()) {
            throw new SQLException("Order placement requires a connection without an active transaction.");
        }

        connection.setAutoCommit(false);
        boolean restoreAutoCommit = true;
        long orderId;
        K2703107OrderStatusChangeEvent event;
        try {
            K2703107Order currentOrder = rebuildOrderWithCurrentData(order);
            Map<String, Integer> requestedQuantities = collectRequestedQuantities(order);
            // Reuse Strategy pricing before reserving stock; this also enforces category minimums.
            pricingService.calculate(currentOrder);

            // Conditional updates protect against stock changing after the catalogue reads.
            for (Map.Entry<String, Integer> requested : requestedQuantities.entrySet()) {
                if (!productRepository.deductAvailableStock(
                        requested.getKey(), requested.getValue())) {
                    throw new IllegalStateException(
                            "Stock changed or is insufficient for product "
                                    + requested.getKey() + ".");
                }
            }

            orderId = orderRepository.saveOrder(currentOrder);
            K2703107Order savedOrder = orderRepository.findById(orderId)
                    .orElseThrow(() -> new SQLException("Saved order could not be reloaded."));
            invoiceRepository.save(invoiceService.generate(savedOrder));
            event = new K2703107OrderStatusChangeEvent(
                    orderId,
                    savedOrder.customer().customerId(),
                    null,
                    K2703107OrderStatus.PLACED,
                    Instant.now());
            notificationRepository.saveNotification(event);
            connection.commit();
        } catch (SQLException | RuntimeException failure) {
            try {
                connection.rollback();
            } catch (SQLException rollbackFailure) {
                restoreAutoCommit = false;
                failure.addSuppressed(rollbackFailure);
                try {
                    connection.close();
                } catch (SQLException closeFailure) {
                    failure.addSuppressed(closeFailure);
                }
            }
            throw failure;
        } finally {
            if (restoreAutoCommit && !connection.isClosed()) {
                connection.setAutoCommit(true);
            }
        }
        // Publish only after order, invoice, stock, and notification have committed.
        statusSubject.notifyObservers(event);
        return orderId;
    }

    public boolean registerObserver(K2703107OrderStatusObserver observer) {
        return statusSubject.registerObserver(observer);
    }

    public boolean unregisterObserver(K2703107OrderStatusObserver observer) {
        return statusSubject.unregisterObserver(observer);
    }

    public K2703107CustomerNotificationObserver customerNotificationObserver() {
        return customerNotificationObserver;
    }

    private K2703107Order rebuildOrderWithCurrentData(K2703107Order requestedOrder)
            throws SQLException {
        K2703107Customer requestedCustomer = requestedOrder.customer();
        if (!requestedCustomer.isRegistered()) {
            throw new IllegalArgumentException("A registered customer is required.");
        }
        K2703107Customer customer = customerRepository.findById(requestedCustomer.customerId())
                .orElseThrow(() -> new IllegalArgumentException("Order customer no longer exists."));
        Map<String, Integer> quantities = collectRequestedQuantities(requestedOrder);
        K2703107OrderBuilder builder = new K2703107OrderBuilder(
                customerRepository, productCatalogue, clock)
                .customer(customer)
                .deliveryDate(requestedOrder.deliveryDate())
                .deliveryTimeSlot(requestedOrder.deliveryTimeSlot());
        for (Map.Entry<String, Integer> entry : quantities.entrySet()) {
            var currentProduct = productCatalogue.requireAvailableForOrder(entry.getKey());
            if (currentProduct.stockQuantity() < entry.getValue()) {
                throw new IllegalStateException(
                        "Insufficient stock for product " + entry.getKey() + ".");
            }
            builder.addProduct(currentProduct, entry.getValue());
        }
        return builder.build();
    }

    private static Map<String, Integer> collectRequestedQuantities(K2703107Order order) {
        Map<String, Integer> quantitiesByProductId = new LinkedHashMap<>();
        for (K2703107OrderItem item : order.items()) {
            quantitiesByProductId.merge(item.productId(), item.quantity(), Math::addExact);
        }
        return quantitiesByProductId;
    }

    @Override
    public void close() throws SQLException {
        connection.close();
    }
}
