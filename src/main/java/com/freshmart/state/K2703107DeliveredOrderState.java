package com.freshmart.state;

import com.freshmart.model.K2703107OrderStatus;

public final class K2703107DeliveredOrderState implements K2703107OrderState {
    @Override
    public K2703107OrderStatus status() {
        return K2703107OrderStatus.DELIVERED;
    }

    @Override
    public K2703107OrderStatus transitionTo(K2703107OrderStatus requestedStatus) {
        throw K2703107OrderState.invalidTransition(status(), requestedStatus);
    }
}
