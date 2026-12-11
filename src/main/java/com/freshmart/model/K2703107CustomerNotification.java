package com.freshmart.model;

import java.time.Instant;
import java.util.Objects;

/** Persisted in-app notification for one customer order-status change. */
public record K2703107CustomerNotification(
        long notificationId,
        long orderId,
        long customerId,
        K2703107OrderStatus previousStatus,
        K2703107OrderStatus newStatus,
        Instant changedAt) {

    public K2703107CustomerNotification {
        if (notificationId <= 0 || orderId <= 0 || customerId <= 0) {
            throw new IllegalArgumentException("Notification, order, and customer IDs must be positive.");
        }
        Objects.requireNonNull(previousStatus, "Previous status is required.");
        Objects.requireNonNull(newStatus, "New status is required.");
        Objects.requireNonNull(changedAt, "Change date and time are required.");
    }
}
