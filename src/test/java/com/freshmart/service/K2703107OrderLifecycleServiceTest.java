package com.freshmart.service;

import com.freshmart.config.K2703107DatabaseInitializer;
import com.freshmart.model.K2703107Customer;
import com.freshmart.model.K2703107CustomerNotification;
import com.freshmart.model.K2703107Order;
import com.freshmart.model.K2703107OrderBuilder;
import com.freshmart.model.K2703107OrderStatus;
import com.freshmart.model.K2703107OrderStatusChangeEvent;
import com.freshmart.model.K2703107Product;
import com.freshmart.model.K2703107ProductCategory;
import com.freshmart.model.K2703107StockStatus;
import com.freshmart.repository.K2703107CustomerRepository;
import com.freshmart.repository.K2703107OrderRepository;
import com.freshmart.repository.K2703107ProductRepository;
import com.freshmart.observer.K2703107ObserverDispatchException;
import com.freshmart.observer.K2703107OrderStatusObserver;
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
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

@ResourceLock(Resources.SYSTEM_PROPERTIES)
class K2703107OrderLifecycleServiceTest {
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
    private K2703107OrderPlacementService placementService;
    private K2703107OrderLifecycleService lifecycleService;

    @BeforeEach
    void setUp() throws SQLException {
        originalUserDirectory = System.getProperty("user.dir");
        System.setProperty("user.dir", temporaryDirectory.toString());
        K2703107DatabaseInitializer.initialize();
        customerRepository = new K2703107CustomerRepository();
        productRepository = new K2703107ProductRepository();
        productCatalogue = new K2703107ProductCatalogue(productRepository);
        orderRepository = new K2703107OrderRepository();
        placementService = new K2703107OrderPlacementService(
                com.freshmart.config.K2703107DatabaseConfig.getConnection(), FIXED_CLOCK);
        lifecycleService = new K2703107OrderLifecycleService();
        productRepository.addProduct(new K2703107Product(
                "P-LIFECYCLE", "Lifecycle Product", K2703107ProductCategory.FRUITS,
                new BigDecimal("2500.00"), 100, K2703107StockStatus.IN_STOCK));
    }

    @AfterEach
    void tearDown() throws SQLException {
        try {
            if (lifecycleService != null) {
                lifecycleService.close();
            }
            if (placementService != null) {
                placementService.close();
            }
            if (orderRepository != null) {
                orderRepository.close();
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
    void transitionsPlacedOrderToOutForDeliveryAndPersistsStatus() throws SQLException {
        K2703107Customer customer = createCustomer("NIC-OUT", "out@example.com");
        long orderId = placeOrder(customer);

        K2703107Order transitioned = lifecycleService.transitionOrderStatus(
                orderId, K2703107OrderStatus.OUT_FOR_DELIVERY);

        assertEquals(K2703107OrderStatus.OUT_FOR_DELIVERY, transitioned.status());
        assertEquals(K2703107OrderStatus.OUT_FOR_DELIVERY,
                orderRepository.findById(orderId).orElseThrow().status());
    }

    @Test
    void transitionsPlacedOrderToCancelled() throws SQLException {
        K2703107Customer customer = createCustomer("NIC-CANCEL", "cancel@example.com");
        long orderId = placeOrder(customer);

        K2703107Order cancelled = lifecycleService.cancelOrder(orderId, customer.customerId());

        assertEquals(K2703107OrderStatus.CANCELLED, cancelled.status());
        assertEquals(K2703107OrderStatus.CANCELLED,
                orderRepository.findById(orderId).orElseThrow().status());
        assertEquals(100, productRepository.findById("P-LIFECYCLE").orElseThrow().stockQuantity());
        assertThrows(IllegalStateException.class,
                () -> lifecycleService.cancelOrder(orderId, customer.customerId()));
        assertEquals(100, productRepository.findById("P-LIFECYCLE").orElseThrow().stockQuantity());
    }

    @Test
    void cancellationRestoresOutOfStockProductAndSetsItBackInStock() throws SQLException {
        productRepository.updateStock("P-LIFECYCLE", 1, K2703107StockStatus.IN_STOCK);
        K2703107Customer customer = createCustomer("NIC-RESTORE-LAST", "restore-last@example.com");
        long orderId = placeOrder(customer);
        assertEquals(K2703107StockStatus.OUT_OF_STOCK,
                productRepository.findById("P-LIFECYCLE").orElseThrow().stockStatus());

        lifecycleService.cancelOrder(orderId, customer.customerId());

        K2703107Product restored = productRepository.findById("P-LIFECYCLE").orElseThrow();
        assertEquals(1, restored.stockQuantity());
        assertEquals(K2703107StockStatus.IN_STOCK, restored.stockStatus());
    }

    @Test
    void cancellationRestoresMultipleOrderProducts() throws SQLException {
        productRepository.addProduct(new K2703107Product(
                "P-SECOND", "Household pack", K2703107ProductCategory.HOUSEHOLD_ESSENTIALS,
                new BigDecimal("4000.00"), 7, K2703107StockStatus.IN_STOCK));
        K2703107Customer customer = createCustomer("NIC-MULTI-RESTORE", "multi-restore@example.com");
        K2703107Order order = new K2703107OrderBuilder(
                customerRepository, productCatalogue, FIXED_CLOCK)
                .customer(customer)
                .addProduct(productRepository.findById("P-LIFECYCLE").orElseThrow(), 2)
                .addProduct(productRepository.findById("P-SECOND").orElseThrow(), 3)
                .deliveryDate(ORDER_DATE.plusDays(1))
                .deliveryTimeSlot("09:00-12:00")
                .build();
        long orderId = placementService.placeOrder(order);

        lifecycleService.cancelOrder(orderId, customer.customerId());

        assertEquals(100, productRepository.findById("P-LIFECYCLE").orElseThrow().stockQuantity());
        assertEquals(7, productRepository.findById("P-SECOND").orElseThrow().stockQuantity());
    }

    @Test
    void cancellationNotificationFailureRollsBackStatusAndStockRestoration() throws SQLException {
        K2703107Customer customer = createCustomer("NIC-CANCEL-ROLLBACK", "cancel-rollback@example.com");
        long orderId = placeOrder(customer);
        List<K2703107OrderStatusChangeEvent> received = new ArrayList<>();
        lifecycleService.registerObserver(received::add);
        try (Connection connection =
                     com.freshmart.config.K2703107DatabaseConfig.getConnection();
             Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TRIGGER fail_cancellation_notification
                    BEFORE INSERT ON order_notifications
                    WHEN NEW.new_status = 'CANCELLED'
                    BEGIN
                        SELECT RAISE(ABORT, 'simulated cancellation notification failure');
                    END
                    """);
        }

        assertThrows(SQLException.class,
                () -> lifecycleService.cancelOrder(orderId, customer.customerId()));

        assertEquals(K2703107OrderStatus.PLACED,
                orderRepository.findById(orderId).orElseThrow().status());
        assertEquals(99, productRepository.findById("P-LIFECYCLE").orElseThrow().stockQuantity());
        assertEquals(1, lifecycleService.getNotificationsForCustomer(customer.customerId()).size());
        assertTrue(received.isEmpty());
    }

    @Test
    void concurrentCancellationRequestsRestoreStockOnlyOnce() throws Exception {
        K2703107Customer customer = createCustomer("NIC-CONCURRENT", "concurrent@example.com");
        long orderId = placeOrder(customer);
        CountDownLatch start = new CountDownLatch(1);
        K2703107OrderLifecycleService otherLifecycle = new K2703107OrderLifecycleService(
                com.freshmart.config.K2703107DatabaseConfig.getConnection());
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<Boolean> first = executor.submit(() -> attemptConcurrentCancel(
                    start, lifecycleService, orderId, customer.customerId()));
            Future<Boolean> second = executor.submit(() -> attemptConcurrentCancel(
                    start, otherLifecycle, orderId, customer.customerId()));
            start.countDown();
            assertNotEquals(first.get(), second.get(),
                    "Exactly one cancellation request should commit.");
        } finally {
            executor.shutdownNow();
            otherLifecycle.close();
        }

        assertEquals(K2703107OrderStatus.CANCELLED,
                orderRepository.findById(orderId).orElseThrow().status());
        assertEquals(100, productRepository.findById("P-LIFECYCLE").orElseThrow().stockQuantity());
    }

    private static boolean attemptConcurrentCancel(
            CountDownLatch start,
            K2703107OrderLifecycleService service,
            long orderId,
            long customerId) throws InterruptedException {
        start.await();
        try {
            service.cancelOrder(orderId, customerId);
            return true;
        } catch (IllegalStateException | SQLException expectedRaceLoss) {
            return false;
        }
    }

    @Test
    void transitionsOutForDeliveryOrderToDelivered() throws SQLException {
        K2703107Customer customer = createCustomer("NIC-DELIVERED", "delivered@example.com");
        long orderId = placeOrder(customer);
        lifecycleService.transitionOrderStatus(orderId, K2703107OrderStatus.OUT_FOR_DELIVERY);

        K2703107Order delivered = lifecycleService.transitionOrderStatus(
                orderId, K2703107OrderStatus.DELIVERED);

        assertEquals(K2703107OrderStatus.DELIVERED, delivered.status());
        assertEquals(K2703107OrderStatus.DELIVERED,
                orderRepository.findById(orderId).orElseThrow().status());
    }

    @Test
    void rejectsCancellationAfterDispatch() throws SQLException {
        K2703107Customer customer = createCustomer("NIC-DISPATCH", "dispatch@example.com");
        long orderId = placeOrder(customer);
        lifecycleService.transitionOrderStatus(orderId, K2703107OrderStatus.OUT_FOR_DELIVERY);

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> lifecycleService.cancelOrder(orderId, customer.customerId()));

        assertTrue(error.getMessage().contains("OUT_FOR_DELIVERY"));
        assertEquals(K2703107OrderStatus.OUT_FOR_DELIVERY,
                orderRepository.findById(orderId).orElseThrow().status());
        assertEquals(99, productRepository.findById("P-LIFECYCLE").orElseThrow().stockQuantity());
    }

    @Test
    void rejectsTransitionsFromDeliveredState() throws SQLException {
        K2703107Customer customer = createCustomer("NIC-DONE", "done@example.com");
        long orderId = placeOrder(customer);
        lifecycleService.transitionOrderStatus(orderId, K2703107OrderStatus.OUT_FOR_DELIVERY);
        lifecycleService.transitionOrderStatus(orderId, K2703107OrderStatus.DELIVERED);

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> lifecycleService.transitionOrderStatus(
                        orderId, K2703107OrderStatus.CANCELLED));

        assertTrue(error.getMessage().contains("DELIVERED"));
        assertEquals(K2703107OrderStatus.DELIVERED,
                orderRepository.findById(orderId).orElseThrow().status());
    }

    @Test
    void rejectsTransitionsFromCancelledState() throws SQLException {
        K2703107Customer customer = createCustomer("NIC-STOP", "stop@example.com");
        long orderId = placeOrder(customer);
        lifecycleService.cancelOrder(orderId, customer.customerId());

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> lifecycleService.transitionOrderStatus(
                        orderId, K2703107OrderStatus.OUT_FOR_DELIVERY));

        assertTrue(error.getMessage().contains("CANCELLED"));
        assertEquals(K2703107OrderStatus.CANCELLED,
                orderRepository.findById(orderId).orElseThrow().status());
    }

    @Test
    void orderHistoryReflectsCurrentPersistedStatuses() throws SQLException {
        K2703107Customer customer = createCustomer("NIC-HISTORY", "history@example.com");
        long firstOrder = placeOrder(customer);
        long secondOrder = placeOrder(customer);
        lifecycleService.transitionOrderStatus(firstOrder, K2703107OrderStatus.OUT_FOR_DELIVERY);
        lifecycleService.cancelOrder(secondOrder, customer.customerId());

        Map<Long, K2703107OrderStatus> statuses = orderRepository
                .listOrdersByCustomerId(customer.customerId()).stream()
                .collect(Collectors.toMap(K2703107Order::orderId, K2703107Order::status));

        assertEquals(K2703107OrderStatus.OUT_FOR_DELIVERY, statuses.get(firstOrder));
        assertEquals(K2703107OrderStatus.CANCELLED, statuses.get(secondOrder));
    }

    @Test
    void customerCannotCancelAnotherCustomersOrder() throws SQLException {
        K2703107Customer owner = createCustomer("NIC-OWNER", "owner@example.com");
        K2703107Customer other = createCustomer("NIC-OTHER", "other@example.com");
        long orderId = placeOrder(owner);

        assertThrows(IllegalArgumentException.class,
                () -> lifecycleService.cancelOrder(orderId, other.customerId()));
        assertEquals(K2703107OrderStatus.PLACED,
                orderRepository.findById(orderId).orElseThrow().status());
        assertEquals(99, productRepository.findById("P-LIFECYCLE").orElseThrow().stockQuantity());
    }

    @Test
    void observersAndCustomerNotificationReceiveCommittedStatusEvent() throws SQLException {
        K2703107Customer customer = createCustomer("NIC-NOTIFY", "notify@example.com");
        long orderId = placeOrder(customer);
        List<K2703107OrderStatusChangeEvent> received = new ArrayList<>();
        K2703107OrderStatusObserver observer = event -> {
            received.add(event);
            assertEquals(K2703107OrderStatus.OUT_FOR_DELIVERY,
                    orderRepository.findById(orderId).orElseThrow().status());
            assertEquals(2, lifecycleService.getNotificationsForCustomer(customer.customerId()).size());
        };
        assertTrue(lifecycleService.registerObserver(observer));

        lifecycleService.transitionOrderStatus(orderId, K2703107OrderStatus.OUT_FOR_DELIVERY);

        assertEquals(1, received.size());
        K2703107OrderStatusChangeEvent event = received.get(0);
        assertEquals(orderId, event.orderId());
        assertEquals(customer.customerId(), event.customerId());
        assertEquals(K2703107OrderStatus.PLACED, event.previousStatus());
        assertEquals(K2703107OrderStatus.OUT_FOR_DELIVERY, event.newStatus());
        assertNotNull(event.changedAt());

        List<K2703107CustomerNotification> notifications =
                lifecycleService.getNotificationsForCustomer(customer.customerId());
        assertEquals(2, notifications.size());
        assertEquals(event.previousStatus(), notifications.get(0).previousStatus());
        assertEquals(event.newStatus(), notifications.get(0).newStatus());
        assertEquals(event.changedAt(), notifications.get(0).changedAt());
        assertEquals(K2703107OrderStatus.PLACED, notifications.get(1).newStatus());
        assertEquals(List.of(event),
                lifecycleService.customerNotificationObserver()
                        .receivedEventsForCustomer(customer.customerId()));
    }

    @Test
    void multipleObserversReceiveEventsAndUnregisteredObserverStopsReceiving() throws SQLException {
        K2703107Customer customer = createCustomer("NIC-MULTI-OBS", "multi-obs@example.com");
        long orderId = placeOrder(customer);
        List<K2703107OrderStatusChangeEvent> firstEvents = new ArrayList<>();
        List<K2703107OrderStatusChangeEvent> secondEvents = new ArrayList<>();
        K2703107OrderStatusObserver first = firstEvents::add;
        K2703107OrderStatusObserver second = secondEvents::add;
        lifecycleService.registerObserver(first);
        lifecycleService.registerObserver(second);

        lifecycleService.transitionOrderStatus(orderId, K2703107OrderStatus.OUT_FOR_DELIVERY);
        assertTrue(lifecycleService.unregisterObserver(second));
        lifecycleService.transitionOrderStatus(orderId, K2703107OrderStatus.DELIVERED);

        assertEquals(2, firstEvents.size());
        assertEquals(1, secondEvents.size());
    }

    @Test
    void rejectedTransitionCreatesNoNotificationAndSendsNoEvent() throws SQLException {
        K2703107Customer customer = createCustomer("NIC-REJECT", "reject@example.com");
        long orderId = placeOrder(customer);
        List<K2703107OrderStatusChangeEvent> received = new ArrayList<>();
        lifecycleService.registerObserver(received::add);

        assertThrows(IllegalStateException.class, () -> lifecycleService.transitionOrderStatus(
                orderId, K2703107OrderStatus.DELIVERED));

        List<K2703107CustomerNotification> notifications =
                lifecycleService.getNotificationsForCustomer(customer.customerId());
        assertEquals(1, notifications.size());
        assertEquals(K2703107OrderStatus.PLACED, notifications.get(0).newStatus());
        assertTrue(received.isEmpty());
        assertTrue(lifecycleService.customerNotificationObserver().receivedEvents().isEmpty());
    }

    @Test
    void failedNotificationWriteRollsBackStatusAndDoesNotNotifyObservers() throws SQLException {
        K2703107Customer customer = createCustomer("NIC-DB-FAIL", "db-fail@example.com");
        long orderId = placeOrder(customer);
        List<K2703107OrderStatusChangeEvent> received = new ArrayList<>();
        lifecycleService.registerObserver(received::add);
        try (Connection connection = com.freshmart.config.K2703107DatabaseConfig.getConnection();
             Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TRIGGER fail_notification_insert
                    BEFORE INSERT ON order_notifications
                    BEGIN
                        SELECT RAISE(ABORT, 'simulated notification failure');
                    END
                    """);
        }

        assertThrows(SQLException.class, () -> lifecycleService.transitionOrderStatus(
                orderId, K2703107OrderStatus.OUT_FOR_DELIVERY));

        assertEquals(K2703107OrderStatus.PLACED,
                orderRepository.findById(orderId).orElseThrow().status());
        List<K2703107CustomerNotification> notifications =
                lifecycleService.getNotificationsForCustomer(customer.customerId());
        assertEquals(1, notifications.size());
        assertEquals(K2703107OrderStatus.PLACED, notifications.get(0).newStatus());
        assertTrue(received.isEmpty());
    }

    @Test
    void eachCustomerCanRetrieveOnlyTheirOwnNotifications() throws SQLException {
        K2703107Customer customerA = createCustomer("NIC-NOTIFY-A", "notify-a@example.com");
        K2703107Customer customerB = createCustomer("NIC-NOTIFY-B", "notify-b@example.com");
        long orderA = placeOrder(customerA);
        long orderB = placeOrder(customerB);
        lifecycleService.transitionOrderStatus(orderA, K2703107OrderStatus.OUT_FOR_DELIVERY);
        lifecycleService.transitionOrderStatus(orderB, K2703107OrderStatus.OUT_FOR_DELIVERY);

        List<K2703107CustomerNotification> notificationsA =
                lifecycleService.getNotificationsForCustomer(customerA.customerId());
        List<K2703107CustomerNotification> notificationsB =
                lifecycleService.getNotificationsForCustomer(customerB.customerId());

        assertEquals(2, notificationsA.size());
        assertTrue(notificationsA.stream().allMatch(n -> n.customerId() == customerA.customerId()
                && n.orderId() == orderA));
        assertEquals(2, notificationsB.size());
        assertTrue(notificationsB.stream().allMatch(n -> n.customerId() == customerB.customerId()
                && n.orderId() == orderB));
    }

    @Test
    void observerFailuresAreReportedAfterCommittedNotificationAndOtherObserversRun()
            throws SQLException {
        K2703107Customer customer = createCustomer("NIC-OBSERVER-FAIL", "observer-fail@example.com");
        long orderId = placeOrder(customer);
        List<K2703107OrderStatusChangeEvent> successfulObserverEvents = new ArrayList<>();
        lifecycleService.registerObserver(event -> {
            throw new IllegalStateException("simulated observer failure");
        });
        lifecycleService.registerObserver(successfulObserverEvents::add);

        K2703107ObserverDispatchException failure = assertThrows(
                K2703107ObserverDispatchException.class,
                () -> lifecycleService.transitionOrderStatus(
                        orderId, K2703107OrderStatus.OUT_FOR_DELIVERY));

        assertEquals(1, failure.failedObserverCount());
        assertTrue(failure.getMessage().contains("was committed"));
        assertEquals(1, successfulObserverEvents.size());
        assertEquals(K2703107OrderStatus.OUT_FOR_DELIVERY,
                orderRepository.findById(orderId).orElseThrow().status());
        assertEquals(2, lifecycleService.getNotificationsForCustomer(customer.customerId()).size());
    }

    private K2703107Customer createCustomer(String nic, String email) throws SQLException {
        return customerRepository.registerCustomer(new K2703107Customer(
                nic, "Lifecycle Customer", "077 123 4567", "Colombo", email));
    }

    private long placeOrder(K2703107Customer customer) throws SQLException {
        K2703107Product product = productRepository.findById("P-LIFECYCLE").orElseThrow();
        K2703107Order order = new K2703107OrderBuilder(
                customerRepository, productCatalogue, FIXED_CLOCK)
                .customer(customer)
                .addProduct(product, 1)
                .deliveryDate(ORDER_DATE.plusDays(1))
                .deliveryTimeSlot("09:00-12:00")
                .build();
        return placementService.placeOrder(order);
    }
}
