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
        Instant changedAt,
        String message) {

    public K2703107CustomerNotification {
        if (notificationId <= 0 || orderId <= 0 || customerId <= 0) {
            throw new IllegalArgumentException("Notification, order, and customer IDs must be positive.");
        }
        Objects.requireNonNull(newStatus, "New status is required.");
        if (previousStatus == null && newStatus != K2703107OrderStatus.PLACED) {
            throw new IllegalArgumentException(
                    "Only an initial PLACED notification may omit its previous status.");
        }
        Objects.requireNonNull(changedAt, "Change date and time are required.");
        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("Notification message is required.");
        }
    }
}
