package com.freshmart.observer;

import java.util.List;

/** Indicates that persistence succeeded but one or more post-commit observers failed. */
public final class K2703107ObserverDispatchException extends RuntimeException {
    private final int failedObserverCount;

    public K2703107ObserverDispatchException(long orderId, List<Exception> failures) {
        super("Order " + orderId + " was committed, but " + failures.size()
                + " observer(s) failed.", firstFailure(failures));
        if (failures.isEmpty()) {
            throw new IllegalArgumentException("At least one observer failure is required.");
        }
        failedObserverCount = failures.size();
        for (int index = 1; index < failures.size(); index++) {
            addSuppressed(failures.get(index));
        }
    }

    public int failedObserverCount() {
        return failedObserverCount;
    }

    private static Exception firstFailure(List<Exception> failures) {
        if (failures == null || failures.isEmpty()) {
            throw new IllegalArgumentException("At least one observer failure is required.");
        }
        return failures.get(0);
    }
}
