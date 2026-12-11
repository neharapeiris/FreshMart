package com.freshmart.observer;

import com.freshmart.model.K2703107OrderStatusChangeEvent;

/** Receives an event only after its database transaction has committed. */
@FunctionalInterface
public interface K2703107OrderStatusObserver {
    void onOrderStatusChanged(K2703107OrderStatusChangeEvent event) throws Exception;
}
