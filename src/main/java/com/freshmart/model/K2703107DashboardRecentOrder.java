package com.freshmart.model;

/** Compact recent-order view for the dashboard, with the saved invoice total when present. */
public record K2703107DashboardRecentOrder(
        long orderId,
        String customerName,
        String orderDate,
        K2703107OrderStatus status,
        String finalAmount,
        boolean invoiceAvailable) {
}
