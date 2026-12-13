package com.freshmart.service;

import com.freshmart.config.K2703107DatabaseConfig;
import com.freshmart.config.K2703107DatabaseInitializer;
import com.freshmart.model.K2703107Customer;
import com.freshmart.model.K2703107Order;
import com.freshmart.model.K2703107OrderBuilder;
import com.freshmart.model.K2703107OrderItem;
import com.freshmart.model.K2703107OrderStatus;
import com.freshmart.model.K2703107OrderStatusChangeEvent;
import com.freshmart.model.K2703107Product;
import com.freshmart.model.K2703107ProductCategory;
import com.freshmart.model.K2703107StockStatus;
import com.freshmart.repository.K2703107CustomerRepository;
import com.freshmart.repository.K2703107OrderRepository;
import com.freshmart.repository.K2703107NotificationRepository;
import com.freshmart.repository.K2703107ProductRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

@ResourceLock(Resources.SYSTEM_PROPERTIES)
class K2703107OrderPlacementServiceTest {
    private static final LocalDate ORDER_DATE = LocalDate.of(2026, 6, 15);
    private static final Clock FIXED_CLOCK = Clock.fixed(
            Instant.parse("2026-06-15T12:00:00Z"), ZoneOffset.UTC);

    @TempDir
    Path temporaryDirectory;

    private String originalUserDirectory;
    private K2703107CustomerRepository customerRepository;
    private K2703107ProductRepository productRepository;
    private K2703107ProductCatalogue productCatalogue;
    private K2703107OrderRepository orderRepository;
    private K2703107NotificationRepository notificationRepository;
    private K2703107OrderPlacementService placementService;

    @BeforeEach
    void setUp() throws SQLException {
        originalUserDirectory = System.getProperty("user.dir");
        System.setProperty("user.dir", temporaryDirectory.toString());
        K2703107DatabaseInitializer.initialize();
        customerRepository = new K2703107CustomerRepository();
        productRepository = new K2703107ProductRepository();
        productCatalogue = new K2703107ProductCatalogue(productRepository);
        orderRepository = new K2703107OrderRepository();
        notificationRepository = new K2703107NotificationRepository();
        placementService = new K2703107OrderPlacementService(
                K2703107DatabaseConfig.getConnection(), FIXED_CLOCK);
    }

    @AfterEach
    void tearDown() throws SQLException {
        try {
            if (placementService != null) {
                placementService.close();
            }
            if (orderRepository != null) {
                orderRepository.close();
            }
            if (notificationRepository != null) {
                notificationRepository.close();
            }
            if (productRepository != null) {
                productRepository.close();
            }
            if (customerRepository != null) {
                customerRepository.close();
            }
        } finally {
            if (originalUserDirectory == null) {
                System.clearProperty("user.dir");
            } else {
                System.setProperty("user.dir", originalUserDirectory);
            }
        }
    }

    @Test
    void placesOrderAndPersistsOrderItems() throws SQLException {
        K2703107Customer customer = registerCustomer("NIC-PLACED", "placed@example.com");
        addProduct("P-101", "Carrot", K2703107ProductCategory.VEGETABLES,
                K2703107StockStatus.IN_STOCK, 5);
        K2703107Order order = buildOrder(customer, List.of(
                selection("P-101", "Carrot", K2703107ProductCategory.VEGETABLES, 2)));

        long orderId = placementService.placeOrder(order);

        K2703107Order saved = orderRepository.findById(orderId).orElseThrow();
        assertTrue(saved.isPersisted());
        assertEquals(orderId, saved.orderId());
        assertEquals(customer.customerId(), saved.customer().customerId());
        assertEquals(LocalDate.of(2026, 6, 16), saved.deliveryDate());
        assertEquals("09:00-12:00", saved.deliveryTimeSlot());
        assertEquals("P-101", saved.items().get(0).productId());
        assertEquals("Carrot", saved.items().get(0).productName());
        assertEquals(2, saved.items().get(0).quantity());

        K2703107Product remaining = productRepository.findById("P-101").orElseThrow();
        assertEquals(3, remaining.stockQuantity());
        assertEquals(K2703107StockStatus.IN_STOCK, remaining.stockStatus());
        var notifications = notificationRepository.findByCustomerId(customer.customerId());
        assertEquals(1, notifications.size());
        assertEquals(orderId, notifications.get(0).orderId());
        assertEquals(K2703107OrderStatus.PLACED, notifications.get(0).newStatus());
        assertNull(notifications.get(0).previousStatus());
        assertTrue(notifications.get(0).message().contains("placed successfully"));
        assertEquals(1, placementService.customerNotificationObserver().receivedEvents().size());
        try (Connection connection = K2703107DatabaseConfig.getConnection()) {
            connection.setAutoCommit(false);
            K2703107NotificationRepository duplicateAttempt =
                    new K2703107NotificationRepository(connection);
            assertThrows(SQLException.class, () -> duplicateAttempt.saveNotification(
                    placementService.customerNotificationObserver().receivedEvents().get(0)));
            connection.rollback();
        }
    }

    @Test
    void publishesPlacedEventOnlyAfterOrderInvoiceAndNotificationCommit() throws Exception {
        K2703107Customer customer = registerCustomer("NIC-PLACED-EVENT", "placed-event@example.com");
        addProduct("P-102", "Carrot", K2703107ProductCategory.VEGETABLES,
                K2703107StockStatus.IN_STOCK, 5);
        K2703107Order order = buildOrder(customer, List.of(
                selection("P-102", "Carrot", K2703107ProductCategory.VEGETABLES, 1)));
        AtomicBoolean observedCommittedRows = new AtomicBoolean();

        placementService.registerObserver(event -> {
            assertEquals(K2703107OrderStatus.PLACED, event.newStatus());
            assertNull(event.previousStatus());
            try (Connection committedConnection = K2703107DatabaseConfig.getConnection();
                 java.sql.PreparedStatement statement = committedConnection.prepareStatement("""
                         SELECT (SELECT COUNT(*) FROM orders WHERE order_id = ?) AS orders_count,
                                (SELECT COUNT(*) FROM invoices WHERE order_id = ?) AS invoices_count,
                                (SELECT COUNT(*) FROM order_notifications
                                 WHERE order_id = ? AND new_status = 'PLACED') AS notifications_count
                         """)) {
                statement.setLong(1, event.orderId());
                statement.setLong(2, event.orderId());
                statement.setLong(3, event.orderId());
                try (var rows = statement.executeQuery()) {
                    assertTrue(rows.next());
                    assertEquals(1, rows.getInt("orders_count"));
                    assertEquals(1, rows.getInt("invoices_count"));
                    assertEquals(1, rows.getInt("notifications_count"));
                }
            }
            observedCommittedRows.set(true);
        });

        long orderId = placementService.placeOrder(order);

        assertTrue(observedCommittedRows.get());
        assertEquals(orderId, placementService.customerNotificationObserver()
                .receivedEvents().get(0).orderId());
    }

    @Test
    void retrievesOrderHistoryForCustomer() throws SQLException {
        K2703107Customer customer = registerCustomer("NIC-HISTORY", "history@example.com");
        K2703107Customer otherCustomer = registerCustomer("NIC-OTHER", "other@example.com");
        addProduct("P-201", "Apple", K2703107ProductCategory.FRUITS,
                K2703107StockStatus.IN_STOCK, 10);

        placementService.placeOrder(buildOrder(customer, List.of(
                selection("P-201", "Apple", K2703107ProductCategory.FRUITS, 1))));
        placementService.placeOrder(buildOrder(customer, List.of(
                selection("P-201", "Apple", K2703107ProductCategory.FRUITS, 1))));
        placementService.placeOrder(buildOrder(otherCustomer, List.of(
                selection("P-201", "Apple", K2703107ProductCategory.FRUITS, 1))));

        List<K2703107Order> history = orderRepository.listOrdersByCustomerId(customer.customerId());
        assertEquals(2, history.size());
        assertTrue(history.stream().allMatch(order ->
                order.customer().customerId() == customer.customerId()));
        assertEquals(1, orderRepository.listOrdersByCustomerId(otherCustomer.customerId()).size());
    }

    @Test
    void rejectsInsufficientStock() throws SQLException {
        K2703107Customer customer = registerCustomer("NIC-LIMIT", "limit@example.com");
        addProduct("P-301", "Milk", K2703107ProductCategory.DAIRY,
                K2703107StockStatus.IN_STOCK, 3);
        K2703107Order order = buildOrder(customer, List.of(
                selection("P-301", "Milk", K2703107ProductCategory.DAIRY, 3)));
        productRepository.updateStock("P-301", 2, K2703107StockStatus.IN_STOCK);

        assertThrows(IllegalStateException.class, () -> placementService.placeOrder(order));
        assertTrue(orderRepository.listOrdersByCustomerId(customer.customerId()).isEmpty());
        assertEquals(2, productRepository.findById("P-301").orElseThrow().stockQuantity());
    }

    @Test
    void rejectsProductThatBecameUnavailableAfterBuilding() throws SQLException {
        K2703107Customer customer = registerCustomer("NIC-STALE", "stale@example.com");
        addProduct("P-401", "Yogurt", K2703107ProductCategory.DAIRY,
                K2703107StockStatus.IN_STOCK, 4);
        K2703107Order order = buildOrder(customer, List.of(
                selection("P-401", "Yogurt", K2703107ProductCategory.DAIRY, 1)));
        productRepository.updateStock("P-401", 0, K2703107StockStatus.OUT_OF_STOCK);

        assertThrows(IllegalStateException.class, () -> placementService.placeOrder(order));
        assertTrue(orderRepository.listOrdersByCustomerId(customer.customerId()).isEmpty());
    }

    @Test
    void rejectsDeliveryDateThatPassedAfterOrderWasBuilt() throws Exception {
        K2703107Customer customer = registerCustomer("NIC-PAST-DATE", "past-date@example.com");
        addProduct("P-PAST-DATE", "Pear", K2703107ProductCategory.FRUITS,
                K2703107StockStatus.IN_STOCK, 2);
        K2703107Order order = buildOrder(customer, List.of(
                selection("P-PAST-DATE", "Pear", K2703107ProductCategory.FRUITS, 1)));
        Clock laterDate = Clock.fixed(
                Instant.parse("2026-06-17T12:00:00Z"), ZoneOffset.UTC);

        try (K2703107OrderPlacementService laterPlacement =
                     new K2703107OrderPlacementService(
                             K2703107DatabaseConfig.getConnection(), laterDate)) {
            assertThrows(IllegalArgumentException.class,
                    () -> laterPlacement.placeOrder(order));
        }
        assertEquals(2, productRepository.findById("P-PAST-DATE").orElseThrow().stockQuantity());
        assertTrue(orderRepository.listOrdersByCustomerId(customer.customerId()).isEmpty());
    }

    @Test
    void rejectsCustomerDeletedAfterOrderWasBuilt() throws SQLException {
        K2703107Customer customer = registerCustomer("NIC-DELETED", "deleted@example.com");
        addProduct("P-501", "Rice", K2703107ProductCategory.HOUSEHOLD_ESSENTIALS,
                K2703107StockStatus.IN_STOCK, 4);
        K2703107Order order = buildOrder(customer, List.of(
                selection("P-501", "Rice", K2703107ProductCategory.HOUSEHOLD_ESSENTIALS, 1)));
        assertTrue(customerRepository.removeCustomer(customer.customerId()));

        assertThrows(IllegalArgumentException.class, () -> placementService.placeOrder(order));
        assertEquals(4, productRepository.findById("P-501").orElseThrow().stockQuantity());
    }

    @Test
    void rollsBackOrderAndStockWhenSavingItemsFails() throws SQLException {
        K2703107Customer customer = registerCustomer("NIC-ROLLBACK", "rollback@example.com");
        addProduct("P-601", "Pear", K2703107ProductCategory.FRUITS,
                K2703107StockStatus.IN_STOCK, 2);
        K2703107Order order = buildOrder(customer, List.of(
                selection("P-601", "Pear", K2703107ProductCategory.FRUITS, 2)));
        List<K2703107OrderStatusChangeEvent> publishedEvents = new ArrayList<>();
        placementService.registerObserver(publishedEvents::add);

        try (Connection connection = K2703107DatabaseConfig.getConnection();
             Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TRIGGER fail_order_item_insert
                    BEFORE INSERT ON order_items
                    BEGIN
                        SELECT RAISE(ABORT, 'simulated order item failure');
                    END
                    """);
        }

        assertThrows(SQLException.class, () -> placementService.placeOrder(order));
        assertTrue(orderRepository.listOrdersByCustomerId(customer.customerId()).isEmpty());
        K2703107Product unchanged = productRepository.findById("P-601").orElseThrow();
        assertEquals(2, unchanged.stockQuantity());
        assertEquals(K2703107StockStatus.IN_STOCK, unchanged.stockStatus());
        assertTrue(notificationRepository.findByCustomerId(customer.customerId()).isEmpty());
        assertTrue(placementService.customerNotificationObserver().receivedEvents().isEmpty());
        assertTrue(publishedEvents.isEmpty());
    }

    @Test
    void placesMultipleProductOrderAndDeductsEachQuantity() throws SQLException {
        K2703107Customer customer = registerCustomer("NIC-MULTI", "multi@example.com");
        addProduct("F-701", "Apple", K2703107ProductCategory.FRUITS,
                K2703107StockStatus.IN_STOCK, 5);
        addProduct("D-702", "Milk", K2703107ProductCategory.DAIRY,
                K2703107StockStatus.IN_STOCK, 3);
        K2703107Order order = buildOrder(customer, List.of(
                selection("F-701", "Apple", K2703107ProductCategory.FRUITS, 2),
                selection("D-702", "Milk", K2703107ProductCategory.DAIRY, 1)));

        long orderId = placementService.placeOrder(order);

        K2703107Order saved = orderRepository.findById(orderId).orElseThrow();
        assertEquals(2, saved.items().size());
        assertEquals(3, productRepository.findById("F-701").orElseThrow().stockQuantity());
        assertEquals(2, productRepository.findById("D-702").orElseThrow().stockQuantity());
    }

    private K2703107Customer registerCustomer(String nic, String email) throws SQLException {
        return customerRepository.registerCustomer(new K2703107Customer(
                nic, "FreshMart Customer", "077 123 4567", "Colombo", email));
    }

    private void addProduct(
            String id,
            String name,
            K2703107ProductCategory category,
            K2703107StockStatus status,
            int quantity) throws SQLException {
        productRepository.addProduct(new K2703107Product(
                id, name, category, minimumPrice(category), quantity, status));
    }

    private static BigDecimal minimumPrice(K2703107ProductCategory category) {
        return switch (category) {
            case VEGETABLES -> new BigDecimal("2000.00");
            case FRUITS -> new BigDecimal("2500.00");
            case DAIRY -> new BigDecimal("3000.00");
            case HOUSEHOLD_ESSENTIALS -> new BigDecimal("4000.00");
        };
    }

    private K2703107Order buildOrder(
            K2703107Customer customer, List<K2703107OrderItem> requestedItems)
            throws SQLException {
        K2703107OrderBuilder builder = new K2703107OrderBuilder(
                customerRepository, productCatalogue, FIXED_CLOCK)
                .customer(customer)
                .deliveryDate(ORDER_DATE.plusDays(1))
                .deliveryTimeSlot("09:00-12:00");
        for (K2703107OrderItem item : requestedItems) {
            K2703107Product product = productRepository.findById(item.productId()).orElseThrow();
            builder.addProduct(product, item.quantity());
        }
        return builder.build();
    }

    private static K2703107OrderItem selection(
            String id, String name, K2703107ProductCategory category, int quantity) {
        return new K2703107OrderItem(
                id, name, category, new BigDecimal("100.00"), quantity);
    }
}
