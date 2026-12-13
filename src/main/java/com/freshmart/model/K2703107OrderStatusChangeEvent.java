package com.freshmart.model;

import java.time.Instant;
import java.util.Objects;

/** Immutable event describing a committed order-status change. */
public record K2703107OrderStatusChangeEvent(
        long orderId,
        long customerId,
        K2703107OrderStatus previousStatus,
        K2703107OrderStatus newStatus,
        Instant changedAt) {

    public K2703107OrderStatusChangeEvent {
        if (orderId <= 0 || customerId <= 0) {
            throw new IllegalArgumentException("Order and customer IDs must be positive.");
        }
        Objects.requireNonNull(newStatus, "New status is required.");
        if (previousStatus == null && newStatus != K2703107OrderStatus.PLACED) {
            throw new IllegalArgumentException(
                    "Only an initial PLACED event may omit its previous status.");
        }
        Objects.requireNonNull(changedAt, "Change date and time are required.");
    }

    /** Creates the customer-facing message in Java from the persisted status event. */
    public String message() {
        return switch (newStatus) {
            case PLACED -> "Your order #" + orderId + " has been placed successfully.";
            case OUT_FOR_DELIVERY -> "Your order #" + orderId + " is out for delivery.";
            case DELIVERED -> "Your order #" + orderId + " has been delivered.";
            case CANCELLED -> "Your order #" + orderId + " has been cancelled.";
        };
    }
}
