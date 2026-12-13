package com.freshmart.model;

import com.freshmart.repository.K2703107CustomerRepository;
import com.freshmart.service.K2703107ProductCatalogue;

import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Step-by-step order construction with customer, stock, and delivery validation. */
public final class K2703107OrderBuilder {
    private final K2703107CustomerRepository customerRepository;
    private final K2703107ProductCatalogue productCatalogue;
    private final Clock clock;
    private final List<K2703107OrderItem> selectedItems = new ArrayList<>();

    private K2703107Customer customer;
    private LocalDate deliveryDate;
    private String deliveryTimeSlot;

    public K2703107OrderBuilder(
            K2703107CustomerRepository customerRepository,
            K2703107ProductCatalogue productCatalogue) {
        this(customerRepository, productCatalogue, Clock.systemDefaultZone());
    }

    /** Clock injection makes future-delivery validation deterministic in tests. */
    public K2703107OrderBuilder(
            K2703107CustomerRepository customerRepository,
            K2703107ProductCatalogue productCatalogue,
            Clock clock) {
        this.customerRepository = Objects.requireNonNull(
                customerRepository, "Customer repository is required.");
        this.productCatalogue = Objects.requireNonNull(
                productCatalogue, "Product catalogue is required.");
        this.clock = Objects.requireNonNull(clock, "Clock is required.");
    }

    public K2703107OrderBuilder customer(K2703107Customer customer) {
        this.customer = customer;
        return this;
    }

    public K2703107OrderBuilder addProduct(K2703107Product product, int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Order item quantity must be positive.");
        }
        selectedItems.add(new K2703107OrderItem(product, quantity));
        return this;
    }

    public K2703107OrderBuilder deliveryDate(LocalDate deliveryDate) {
        this.deliveryDate = deliveryDate;
        return this;
    }

    public K2703107OrderBuilder deliveryTimeSlot(String deliveryTimeSlot) {
        this.deliveryTimeSlot = deliveryTimeSlot == null ? null : deliveryTimeSlot.trim();
        return this;
    }

    public K2703107Order build() throws SQLException {
        K2703107Customer persistedCustomer = resolveCustomer();
        if (selectedItems.isEmpty()) {
            throw new IllegalStateException("An order must contain at least one product.");
        }
        if (deliveryDate == null) {
            throw new IllegalStateException("Delivery date is required.");
        }
        LocalDate today = LocalDate.now(clock);
        if (!deliveryDate.isAfter(today)) {
            throw new IllegalArgumentException(
                    "Delivery date must be in the future; same-day and past delivery are not allowed.");
        }
        if (deliveryTimeSlot == null || deliveryTimeSlot.isBlank()) {
            throw new IllegalStateException("Delivery time slot is required.");
        }

        List<K2703107OrderItem> verifiedItems = new ArrayList<>();
        Map<String, K2703107Product> productsById = new LinkedHashMap<>();
        Map<String, Long> requestedQuantities = new LinkedHashMap<>();
        for (K2703107OrderItem selectedItem : selectedItems) {
            K2703107Product currentProduct = productCatalogue.requireAvailableForOrder(
                    selectedItem.productId());
            productsById.putIfAbsent(currentProduct.productId(), currentProduct);
            requestedQuantities.merge(currentProduct.productId(),
                    (long) selectedItem.quantity(), Long::sum);
            verifiedItems.add(new K2703107OrderItem(currentProduct, selectedItem.quantity()));
        }
        for (Map.Entry<String, Long> requested : requestedQuantities.entrySet()) {
            K2703107Product product = productsById.get(requested.getKey());
            if (requested.getValue() > product.stockQuantity()) {
                throw new IllegalStateException("Requested quantity for product "
                        + product.productId() + " exceeds available stock ("
                        + product.stockQuantity() + ").");
            }
        }

        return new K2703107Order(
                persistedCustomer,
                verifiedItems,
                deliveryDate,
                deliveryTimeSlot,
                K2703107OrderStatus.PLACED);
    }

    private K2703107Customer resolveCustomer() throws SQLException {
        if (customer == null || !customer.isRegistered()) {
            throw new IllegalArgumentException("A registered customer is required.");
        }
        return customerRepository.findById(customer.customerId())
                .orElseThrow(() -> new IllegalArgumentException(
                        "The selected customer does not exist."));
    }
}
