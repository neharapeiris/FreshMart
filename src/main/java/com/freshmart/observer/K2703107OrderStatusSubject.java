package com.freshmart.observer;

import com.freshmart.model.K2703107OrderStatusChangeEvent;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/** Maintains status observers and dispatches events after persistence commits. */
public final class K2703107OrderStatusSubject {
    private final CopyOnWriteArrayList<K2703107OrderStatusObserver> observers =
            new CopyOnWriteArrayList<>();

    public boolean registerObserver(K2703107OrderStatusObserver observer) {
        return observers.addIfAbsent(Objects.requireNonNull(observer, "Observer is required."));
    }

    public boolean unregisterObserver(K2703107OrderStatusObserver observer) {
        return observers.remove(Objects.requireNonNull(observer, "Observer is required."));
    }

    public void notifyObservers(K2703107OrderStatusChangeEvent event) {
        Objects.requireNonNull(event, "Status-change event is required.");
        List<Exception> failures = new java.util.ArrayList<>();
        for (K2703107OrderStatusObserver observer : observers) {
            try {
                observer.onOrderStatusChanged(event);
            } catch (Exception failure) {
                failures.add(failure);
            }
        }
        if (!failures.isEmpty()) {
            throw new K2703107ObserverDispatchException(event.orderId(), failures);
        }
    }
}
