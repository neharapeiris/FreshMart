package com.freshmart.service;

import com.freshmart.config.K2703107DatabaseConfig;
import com.freshmart.model.K2703107CustomerNotification;
import com.freshmart.model.K2703107Order;
import com.freshmart.model.K2703107OrderStatus;
import com.freshmart.model.K2703107OrderStatusChangeEvent;
import com.freshmart.observer.K2703107CustomerNotificationObserver;
import com.freshmart.observer.K2703107OrderStatusObserver;
import com.freshmart.observer.K2703107OrderStatusSubject;
import com.freshmart.repository.K2703107NotificationRepository;
import com.freshmart.repository.K2703107OrderRepository;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/** Applies State-pattern transitions and commits each transition to SQLite atomically. */
public final class K2703107OrderLifecycleService implements AutoCloseable {
    private final Connection connection;
    private final K2703107OrderRepository orderRepository;
    private final K2703107NotificationRepository notificationRepository;
    private final K2703107OrderStatusSubject statusSubject;
    private final K2703107CustomerNotificationObserver customerNotificationObserver;

    public K2703107OrderLifecycleService() throws SQLException {
        this(K2703107DatabaseConfig.getConnection());
    }

    /** The service and repository share one connection for each status transaction. */
    public K2703107OrderLifecycleService(Connection connection) {
        this.connection = Objects.requireNonNull(connection, "Connection is required.");
        this.orderRepository = new K2703107OrderRepository(connection);
        this.notificationRepository = new K2703107NotificationRepository(connection);
        this.statusSubject = new K2703107OrderStatusSubject();
        this.customerNotificationObserver = new K2703107CustomerNotificationObserver();
        this.statusSubject.registerObserver(customerNotificationObserver);
    }

    /** Changes an order status according to the order's current State object. */
    public K2703107Order transitionOrderStatus(long orderId, K2703107OrderStatus requestedStatus)
            throws SQLException {
        return transition(orderId, requestedStatus, null);
    }

    /** Cancels an order only when it belongs to the requesting customer. */
    public K2703107Order cancelOrder(long orderId, long customerId) throws SQLException {
        if (customerId <= 0) {
            throw new IllegalArgumentException("Customer ID must be positive.");
        }
        return transition(orderId, K2703107OrderStatus.CANCELLED, customerId);
    }

    public boolean registerObserver(K2703107OrderStatusObserver observer) {
        return statusSubject.registerObserver(observer);
    }

    public boolean unregisterObserver(K2703107OrderStatusObserver observer) {
        return statusSubject.unregisterObserver(observer);
    }

    /** Returns notifications scoped to the supplied customer ID. */
    public List<K2703107CustomerNotification> getNotificationsForCustomer(long customerId)
            throws SQLException {
        return notificationRepository.findByCustomerId(customerId);
    }

    public K2703107CustomerNotificationObserver customerNotificationObserver() {
        return customerNotificationObserver;
    }

    private K2703107Order transition(
            long orderId,
            K2703107OrderStatus requestedStatus,
            Long requestingCustomerId) throws SQLException {
        if (orderId <= 0) {
            throw new IllegalArgumentException("Order ID must be positive.");
        }
        if (!connection.getAutoCommit()) {
            throw new SQLException("Order transition requires a connection without an active transaction.");
        }

        connection.setAutoCommit(false);
        boolean restoreAutoCommit = true;
        K2703107Order updatedOrder;
        K2703107OrderStatusChangeEvent event;
        try {
            K2703107Order currentOrder = orderRepository.findById(orderId)
                    .orElseThrow(() -> new IllegalArgumentException("Order was not found."));
            if (requestingCustomerId != null
                    && currentOrder.customer().customerId() != requestingCustomerId) {
                throw new IllegalArgumentException(
                        "A customer can cancel only their own order.");
            }

            updatedOrder = currentOrder.transitionTo(requestedStatus);
            if (!orderRepository.updateOrderStatus(
                    orderId, currentOrder.status(), updatedOrder.status())) {
                throw new IllegalStateException(
                        "Order status changed before this transition could be saved. Reload the order.");
            }
            event = new K2703107OrderStatusChangeEvent(
                    currentOrder.orderId(),
                    currentOrder.customer().customerId(),
                    currentOrder.status(),
                    updatedOrder.status(),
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
        // The durable row and order status are committed before observers receive the event.
        statusSubject.notifyObservers(event);
        return updatedOrder;
    }

    @Override
    public void close() throws SQLException {
        connection.close();
    }
}
