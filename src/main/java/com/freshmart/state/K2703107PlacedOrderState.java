package com.freshmart.state;

import com.freshmart.model.K2703107OrderStatus;

public final class K2703107PlacedOrderState implements K2703107OrderState {
    @Override
    public K2703107OrderStatus status() {
        return K2703107OrderStatus.PLACED;
    }

    @Override
    public K2703107OrderStatus transitionTo(K2703107OrderStatus requestedStatus) {
        if (requestedStatus == K2703107OrderStatus.OUT_FOR_DELIVERY
                || requestedStatus == K2703107OrderStatus.CANCELLED) {
            return requestedStatus;
        }
        throw K2703107OrderState.invalidTransition(status(), requestedStatus);
    }
}
