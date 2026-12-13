package com.freshmart.model;

import com.freshmart.config.K2703107DatabaseInitializer;
import com.freshmart.repository.K2703107CustomerRepository;
import com.freshmart.repository.K2703107ProductRepository;
import com.freshmart.service.K2703107ProductCatalogue;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;

@ResourceLock(Resources.SYSTEM_PROPERTIES)
class K2703107OrderBuilderTest {
    private static final LocalDate ORDER_DATE = LocalDate.of(2026, 6, 15);
    private static final Clock FIXED_CLOCK = Clock.fixed(
            Instant.parse("2026-06-15T12:00:00Z"), ZoneOffset.UTC);

    @TempDir
    Path temporaryDirectory;

    private String originalUserDirectory;
    private K2703107CustomerRepository customerRepository;
    private K2703107ProductRepository productRepository;
    private K2703107ProductCatalogue productCatalogue;

    @BeforeEach
    void setUp() throws SQLException {
        originalUserDirectory = System.getProperty("user.dir");
        System.setProperty("user.dir", temporaryDirectory.toString());
        K2703107DatabaseInitializer.initialize();
        customerRepository = new K2703107CustomerRepository();
        productRepository = new K2703107ProductRepository();
        productCatalogue = new K2703107ProductCatalogue(productRepository);
    }

    @AfterEach
    void tearDown() throws SQLException {
        try {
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
    void buildsValidOrderWithInitialPlacedStatus() throws SQLException {
        K2703107Customer customer = registerCustomer();
        K2703107Product product = addProduct("P-101", "Carrot",
                K2703107ProductCategory.VEGETABLES, K2703107StockStatus.IN_STOCK, 5);

        K2703107Order order = builder()
                .customer(customer)
                .addProduct(product, 2)
                .deliveryDate(ORDER_DATE.plusDays(1))
                .deliveryTimeSlot("09:00-12:00")
                .build();

        assertEquals(customer.customerId(), order.customer().customerId());
        assertEquals(1, order.items().size());
        assertEquals("P-101", order.items().get(0).productId());
        assertEquals(2, order.items().get(0).quantity());
        assertEquals(ORDER_DATE.plusDays(1), order.deliveryDate());
        assertEquals("09:00-12:00", order.deliveryTimeSlot());
        assertEquals(K2703107OrderStatus.PLACED, order.status());
    }

    @Test
    void rejectsOrderWithoutProducts() throws SQLException {
        assertThrows(IllegalStateException.class, () -> builder()
                .customer(registerCustomer())
                .deliveryDate(ORDER_DATE.plusDays(1))
                .deliveryTimeSlot("09:00-12:00")
                .build());
    }

    @Test
    void rejectsUnregisteredOrMissingCustomer() throws SQLException {
        K2703107Customer unregistered = new K2703107Customer(
                "NIC-NEW", "New Customer", "077 123 4567", "Colombo", "new@example.com");
        K2703107Customer nonexistent = new K2703107Customer(
                999, "NIC-MISSING", "Missing Customer", "071 123 4567",
                "Kandy", "missing@example.com");

        assertThrows(IllegalArgumentException.class, () -> builder()
                .customer(unregistered).build());
        assertThrows(IllegalArgumentException.class, () -> builder()
                .customer(nonexistent).build());
    }

    @Test
    void rejectsUnavailableProducts() throws SQLException {
        K2703107Customer customer = registerCustomer();
        K2703107Product outOfStock = addProduct("P-201", "Milk",
                K2703107ProductCategory.DAIRY, K2703107StockStatus.OUT_OF_STOCK, 0);

        assertThrows(IllegalStateException.class, () -> builder()
                .customer(customer)
                .addProduct(outOfStock, 1)
                .deliveryDate(ORDER_DATE.plusDays(1))
                .deliveryTimeSlot("09:00-12:00")
                .build());
    }

    @Test
    void rejectsZeroAndNegativeQuantities() throws SQLException {
        K2703107Product product = addProduct("P-301", "Apple",
                K2703107ProductCategory.FRUITS, K2703107StockStatus.IN_STOCK, 5);

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> builder().addProduct(product, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> builder().addProduct(product, -1)));
    }

    @Test
    void rejectsSameDayDelivery() throws SQLException {
        K2703107Customer customer = registerCustomer();
        K2703107Product product = addProduct("P-401", "Onion",
                K2703107ProductCategory.VEGETABLES, K2703107StockStatus.IN_STOCK, 5);

        assertThrows(IllegalArgumentException.class, () -> builder()
                .customer(customer)
                .addProduct(product, 1)
                .deliveryDate(ORDER_DATE)
                .deliveryTimeSlot("09:00-12:00")
                .build());
        IllegalArgumentException yesterday = assertThrows(IllegalArgumentException.class,
                () -> builder().customer(customer)
                        .addProduct(product, 1)
                        .deliveryDate(ORDER_DATE.minusDays(1))
                        .deliveryTimeSlot("09:00-12:00")
                        .build());
        assertTrue(yesterday.getMessage().contains("future"));
    }

    @Test
    void acceptsTomorrowAndLaterDeliveryDates() throws SQLException {
        K2703107Customer customer = registerCustomer();
        K2703107Product product = addProduct("P-FUTURE", "Onion",
                K2703107ProductCategory.VEGETABLES, K2703107StockStatus.IN_STOCK, 5);

        K2703107Order tomorrow = builder().customer(customer).addProduct(product, 1)
                .deliveryDate(ORDER_DATE.plusDays(1)).deliveryTimeSlot("09:00-12:00").build();
        K2703107Order later = builder().customer(customer).addProduct(product, 1)
                .deliveryDate(ORDER_DATE.plusDays(30)).deliveryTimeSlot("09:00-12:00").build();

        assertEquals(ORDER_DATE.plusDays(1), tomorrow.deliveryDate());
        assertEquals(ORDER_DATE.plusDays(30), later.deliveryDate());
    }

    @Test
    void acceptsQuantityEqualToAvailableStock() throws SQLException {
        K2703107Customer customer = registerCustomer();
        K2703107Product product = addProduct("P-EQUAL", "Apple",
                K2703107ProductCategory.FRUITS, K2703107StockStatus.IN_STOCK, 5);

        K2703107Order order = builder().customer(customer).addProduct(product, 5)
                .deliveryDate(ORDER_DATE.plusDays(1)).deliveryTimeSlot("09:00-12:00").build();

        assertEquals(5, order.items().get(0).quantity());
    }

    @Test
    void rejectsQuantityGreaterThanAvailableStock() throws SQLException {
        K2703107Customer customer = registerCustomer();
        K2703107Product product = addProduct("P-OVER", "Apple",
                K2703107ProductCategory.FRUITS, K2703107StockStatus.IN_STOCK, 5);

        IllegalStateException failure = assertThrows(IllegalStateException.class,
                () -> builder().customer(customer).addProduct(product, 6)
                        .deliveryDate(ORDER_DATE.plusDays(1))
                        .deliveryTimeSlot("09:00-12:00").build());

        assertTrue(failure.getMessage().contains("exceeds available stock"));
    }

    @Test
    void checksAggregateQuantitiesWhenSameProductIsAddedMoreThanOnce() throws SQLException {
        K2703107Customer customer = registerCustomer();
        K2703107Product product = addProduct("P-DUPLICATE", "Apple",
                K2703107ProductCategory.FRUITS, K2703107StockStatus.IN_STOCK, 5);

        assertThrows(IllegalStateException.class, () -> builder().customer(customer)
                .addProduct(product, 3).addProduct(product, 3)
                .deliveryDate(ORDER_DATE.plusDays(1)).deliveryTimeSlot("09:00-12:00").build());
    }

    @Test
    void rejectsMissingDeliveryDateOrTimeSlot() throws SQLException {
        K2703107Customer customer = registerCustomer();
        K2703107Product product = addProduct("P-501", "Potato",
                K2703107ProductCategory.VEGETABLES, K2703107StockStatus.IN_STOCK, 5);

        assertThrows(IllegalStateException.class, () -> builder()
                .customer(customer)
                .addProduct(product, 1)
                .deliveryTimeSlot("09:00-12:00")
                .build());
        assertThrows(IllegalStateException.class, () -> builder()
                .customer(customer)
                .addProduct(product, 1)
                .deliveryDate(ORDER_DATE.plusDays(1))
                .build());
    }

    @Test
    void buildsOrderWithMultipleProducts() throws SQLException {
        K2703107Customer customer = registerCustomer();
        K2703107Product apples = addProduct("F-601", "Apple",
                K2703107ProductCategory.FRUITS, K2703107StockStatus.IN_STOCK, 2);
        K2703107Product milk = addProduct("D-602", "Milk",
                K2703107ProductCategory.DAIRY, K2703107StockStatus.IN_STOCK, 5);

        K2703107Order order = builder()
                .customer(customer)
                .addProduct(apples, 2)
                .addProduct(milk, 4)
                .deliveryDate(ORDER_DATE.plusDays(2))
                .deliveryTimeSlot("13:00-16:00")
                .build();

        assertEquals(2, order.items().size());
        assertEquals(2, order.items().get(0).quantity());
        assertEquals(4, order.items().get(1).quantity());
        assertThrows(UnsupportedOperationException.class,
                () -> order.items().add(new K2703107OrderItem(apples, 1)));
    }

    private K2703107OrderBuilder builder() {
        return new K2703107OrderBuilder(customerRepository, productCatalogue, FIXED_CLOCK);
    }

    private K2703107Customer registerCustomer() throws SQLException {
        return customerRepository.registerCustomer(new K2703107Customer(
                "NIC-ORDER", "Nimal Perera", "077 123 4567", "Colombo", "nimal@example.com"));
    }

    private K2703107Product addProduct(
            String id,
            String name,
            K2703107ProductCategory category,
            K2703107StockStatus status,
            int quantity) throws SQLException {
        K2703107Product product = new K2703107Product(
                id, name, category, new BigDecimal("100.00"), quantity, status);
        productRepository.addProduct(product);
        return product;
    }
}
