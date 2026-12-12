package com.freshmart.model;

import com.freshmart.state.K2703107CancelledOrderState;
import com.freshmart.state.K2703107DeliveredOrderState;
import com.freshmart.state.K2703107OrderState;
import com.freshmart.state.K2703107OutForDeliveryOrderState;
import com.freshmart.state.K2703107PlacedOrderState;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/** Immutable order data created through {@link K2703107OrderBuilder}. */
public final class K2703107Order {
    private final long orderId;
    private final K2703107Customer customer;
    private final List<K2703107OrderItem> items;
    private final LocalDate deliveryDate;
    private final String deliveryTimeSlot;
    private final K2703107OrderStatus status;
    private final LocalDateTime orderDate;

    K2703107Order(
            K2703107Customer customer,
            List<K2703107OrderItem> items,
            LocalDate deliveryDate,
            String deliveryTimeSlot,
            K2703107OrderStatus status) {
        this(0, customer, items, deliveryDate, deliveryTimeSlot, status, null);
    }

    private K2703107Order(
            long orderId,
            K2703107Customer customer,
            List<K2703107OrderItem> items,
            LocalDate deliveryDate,
            String deliveryTimeSlot,
            K2703107OrderStatus status,
            LocalDateTime orderDate) {
        if (orderId < 0) {
            throw new IllegalArgumentException("Order ID cannot be negative.");
        }
        this.orderId = orderId;
        this.customer = Objects.requireNonNull(customer, "Customer is required.");
        this.items = List.copyOf(items);
        if (this.items.isEmpty()) {
            throw new IllegalArgumentException("An order must contain at least one product.");
        }
        this.deliveryDate = Objects.requireNonNull(deliveryDate, "Delivery date is required.");
        this.deliveryTimeSlot = Objects.requireNonNull(
                deliveryTimeSlot, "Delivery time slot is required.");
        this.status = Objects.requireNonNull(status, "Order status is required.");
        this.orderDate = orderDate;
    }

    /** Reconstructs an order loaded from persistence. */
    public static K2703107Order restoreFromPersistence(
            long orderId,
            K2703107Customer customer,
            List<K2703107OrderItem> items,
            LocalDate deliveryDate,
            String deliveryTimeSlot,
            K2703107OrderStatus status) {
        return restoreFromPersistence(orderId, customer, items, deliveryDate,
                deliveryTimeSlot, status, null);
    }

    /** Reconstructs an order including its database creation timestamp. */
    public static K2703107Order restoreFromPersistence(
            long orderId,
            K2703107Customer customer,
            List<K2703107OrderItem> items,
            LocalDate deliveryDate,
            String deliveryTimeSlot,
            K2703107OrderStatus status,
            LocalDateTime orderDate) {
        if (orderId <= 0) {
            throw new IllegalArgumentException("Persisted order ID must be positive.");
        }
        return new K2703107Order(
                orderId, customer, items, deliveryDate, deliveryTimeSlot, status, orderDate);
    }

    public long orderId() {
        return orderId;
    }

    public boolean isPersisted() {
        return orderId > 0;
    }

    public K2703107Customer customer() {
        return customer;
    }

    public List<K2703107OrderItem> items() {
        return items;
    }

    public LocalDate deliveryDate() {
        return deliveryDate;
    }

    public String deliveryTimeSlot() {
        return deliveryTimeSlot;
    }

    public K2703107OrderStatus status() {
        return status;
    }

    /** Database creation time; null only for a not-yet-persisted order. */
    public LocalDateTime orderDate() {
        return orderDate;
    }

    /** Returns a new order value after the current state permits the requested transition. */
    public K2703107Order transitionTo(K2703107OrderStatus requestedStatus) {
        Objects.requireNonNull(requestedStatus, "Requested order status is required.");
        K2703107OrderState currentState = switch (status) {
            case PLACED -> new K2703107PlacedOrderState();
            case OUT_FOR_DELIVERY -> new K2703107OutForDeliveryOrderState();
            case DELIVERED -> new K2703107DeliveredOrderState();
            case CANCELLED -> new K2703107CancelledOrderState();
        };
        K2703107OrderStatus nextStatus = currentState.transitionTo(requestedStatus);
        return new K2703107Order(
                orderId, customer, items, deliveryDate, deliveryTimeSlot, nextStatus, orderDate);
    }
}
