package com.freshmart.state;

import com.freshmart.model.K2703107OrderStatus;

/** Defines lifecycle behavior for one current order state. */
public interface K2703107OrderState {
    K2703107OrderStatus status();

    K2703107OrderStatus transitionTo(K2703107OrderStatus requestedStatus);

    static IllegalStateException invalidTransition(
            K2703107OrderStatus currentStatus,
            K2703107OrderStatus requestedStatus) {
        return new IllegalStateException(
                "Order cannot transition from " + currentStatus + " to " + requestedStatus + ".");
    }
}
