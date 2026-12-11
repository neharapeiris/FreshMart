package com.freshmart.observer;

import com.freshmart.model.K2703107OrderStatusChangeEvent;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Receives committed events for in-process in-app delivery. Durable notifications
 * are stored by the notification repository in the order-status transaction.
 */
public final class K2703107CustomerNotificationObserver
        implements K2703107OrderStatusObserver {
    private final CopyOnWriteArrayList<K2703107OrderStatusChangeEvent> receivedEvents =
            new CopyOnWriteArrayList<>();

    @Override
    public void onOrderStatusChanged(K2703107OrderStatusChangeEvent event) {
        receivedEvents.add(event);
    }

    public List<K2703107OrderStatusChangeEvent> receivedEvents() {
        return List.copyOf(receivedEvents);
    }

    public List<K2703107OrderStatusChangeEvent> receivedEventsForCustomer(long customerId) {
        if (customerId <= 0) {
            throw new IllegalArgumentException("Customer ID must be positive.");
        }
        return receivedEvents.stream()
                .filter(event -> event.customerId() == customerId)
                .toList();
    }
}
