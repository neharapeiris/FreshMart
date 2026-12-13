package com.freshmart.model;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Database-backed dashboard counts and the latest saved orders. */
public record K2703107DashboardOverview(
        long totalProducts,
        long totalCustomers,
        long totalOrders,
        long totalInventoryQuantity,
        Map<K2703107ProductCategory, Long> productCountsByCategory,
        Map<K2703107StockStatus, Long> productCountsByStockStatus,
        Map<K2703107OrderStatus, Long> orderCountsByStatus,
        List<K2703107DashboardRecentOrder> recentOrders) {

    public K2703107DashboardOverview {
        productCountsByCategory = immutableEnumMap(
                K2703107ProductCategory.class, productCountsByCategory);
        productCountsByStockStatus = immutableEnumMap(
                K2703107StockStatus.class, productCountsByStockStatus);
        orderCountsByStatus = immutableEnumMap(
                K2703107OrderStatus.class, orderCountsByStatus);
        recentOrders = List.copyOf(recentOrders);
    }

    private static <E extends Enum<E>> Map<E, Long> immutableEnumMap(
            Class<E> enumType, Map<E, Long> values) {
        EnumMap<E, Long> copy = new EnumMap<>(enumType);
        copy.putAll(values);
        return Collections.unmodifiableMap(copy);
    }
}
