package com.freshmart.repository;

import com.freshmart.config.K2703107DatabaseInitializer;
import com.freshmart.model.K2703107Product;
import com.freshmart.model.K2703107ProductCategory;
import com.freshmart.model.K2703107StockStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

@ResourceLock(Resources.SYSTEM_PROPERTIES)
class K2703107ProductRepositoryTest {
    @TempDir
    Path temporaryDirectory;

    private String originalUserDirectory;
    private K2703107ProductRepository repository;

    @BeforeEach
    void setUp() throws SQLException {
        originalUserDirectory = System.getProperty("user.dir");
        System.setProperty("user.dir", temporaryDirectory.toString());
        K2703107DatabaseInitializer.initialize();
        repository = new K2703107ProductRepository();
    }

    @AfterEach
    void tearDown() throws SQLException {
        if (repository != null) {
            repository.close();
        }
        if (originalUserDirectory != null) {
            System.setProperty("user.dir", originalUserDirectory);
        }
    }

    @Test
    void createsAndFindsProduct() throws SQLException {
        K2703107Product product = product("V-101", "Carrot", K2703107ProductCategory.VEGETABLES);

        repository.addProduct(product);

        K2703107Product loaded = repository.findById("V-101").orElseThrow();
        assertEquals(product.productId(), loaded.productId());
        assertEquals(product.productName(), loaded.productName());
        assertEquals(product.category(), loaded.category());
        assertEquals(0, product.unitPrice().compareTo(loaded.unitPrice()));
        assertEquals(product.stockQuantity(), loaded.stockQuantity());
        assertEquals(product.stockStatus(), loaded.stockStatus());
        assertEquals("250.00", loaded.unitPrice().toPlainString());
    }

    @Test
    void persistsMoneyAsExactDecimalText() throws SQLException {
        K2703107Product product = new K2703107Product("DECIMAL", "Decimal product",
                K2703107ProductCategory.VEGETABLES, new BigDecimal("12.34"), 3,
                K2703107StockStatus.IN_STOCK);
        repository.addProduct(product);

        K2703107Product loaded = repository.findById("DECIMAL").orElseThrow();

        assertEquals("12.34", loaded.unitPrice().toPlainString());
        try (var connection = com.freshmart.config.K2703107DatabaseConfig.getConnection();
             var statement = connection.createStatement();
             var result = statement.executeQuery(
                     "SELECT typeof(unit_price), unit_price FROM products WHERE product_id = 'DECIMAL'")) {
            assertTrue(result.next());
            assertEquals("text", result.getString(1));
            assertEquals("12.34", result.getString(2));
        }
    }

    @Test
    void rejectsInvalidProductValues() {
        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> new K2703107Product(
                        " ", "Carrot", K2703107ProductCategory.VEGETABLES,
                        new BigDecimal("1.00"), 3, K2703107StockStatus.IN_STOCK)),
                () -> assertThrows(IllegalArgumentException.class, () -> new K2703107Product(
                        "V-102", "Carrot", K2703107ProductCategory.VEGETABLES,
                        BigDecimal.ZERO, 3, K2703107StockStatus.IN_STOCK)),
                () -> assertThrows(IllegalArgumentException.class, () -> new K2703107Product(
                        "V-103", "Carrot", K2703107ProductCategory.VEGETABLES,
                        BigDecimal.ONE, -1, K2703107StockStatus.IN_STOCK)),
                () -> assertThrows(IllegalArgumentException.class, () -> new K2703107Product(
                        "V-104", "Carrot", K2703107ProductCategory.VEGETABLES,
                        new BigDecimal("2000.005"), 3, K2703107StockStatus.IN_STOCK)),
                () -> assertThrows(IllegalArgumentException.class, () -> new K2703107Product(
                        "V-105", "Carrot", K2703107ProductCategory.VEGETABLES,
                        new BigDecimal("-0.01"), 3, K2703107StockStatus.IN_STOCK)));
    }

    @Test
    void acceptsWholeOneAndTwoDecimalPlacePricesAndNormalizesScale() {
        assertEquals("2000.00", productWithPrice("2000").unitPrice().toPlainString());
        assertEquals("12.30", productWithPrice("12.3").unitPrice().toPlainString());
        assertEquals("12.34", productWithPrice("12.34").unitPrice().toPlainString());
        assertEquals("12.00", productWithPrice("12.000").unitPrice().toPlainString());
    }

    @Test
    void searchesProductNameAndIdCaseInsensitively() throws SQLException {
        repository.addProduct(product("V-201", "Carrot", K2703107ProductCategory.VEGETABLES));
        repository.addProduct(product("F-202", "Apple", K2703107ProductCategory.FRUITS));

        assertEquals(List.of("V-201"), repository.search("car").stream()
                .map(K2703107Product::productId).toList());
        assertEquals(List.of("V-201"), repository.search("v-20").stream()
                .map(K2703107Product::productId).toList());
        assertTrue(repository.search("  ").isEmpty());
    }

    @Test
    void filtersProductsByCategory() throws SQLException {
        repository.addProduct(product("V-301", "Carrot", K2703107ProductCategory.VEGETABLES));
        repository.addProduct(product("F-302", "Apple", K2703107ProductCategory.FRUITS));
        repository.addProduct(product("V-303", "Broccoli", K2703107ProductCategory.VEGETABLES));

        assertEquals(List.of("V-303", "V-301"), repository
                .findByCategory(K2703107ProductCategory.VEGETABLES).stream()
                .map(K2703107Product::productId).toList());
    }

    @Test
    void updatesAndRemovesProducts() throws SQLException {
        repository.addProduct(product("V-350", "Carrot", K2703107ProductCategory.VEGETABLES));
        K2703107Product revised = new K2703107Product(
                "V-350", "Baby Carrot", K2703107ProductCategory.VEGETABLES,
                new BigDecimal("275.00"), 8, K2703107StockStatus.LOW_STOCK);

        assertTrue(repository.updateProduct(revised));
        assertEquals("Baby Carrot", repository.findById("V-350").orElseThrow().productName());
        assertFalse(repository.updateProduct(product(
                "missing", "Unknown", K2703107ProductCategory.VEGETABLES)));

        assertTrue(repository.removeProduct("V-350"));
        assertTrue(repository.findById("V-350").isEmpty());
        assertFalse(repository.removeProduct("V-350"));
    }

    @Test
    void updatesStockQuantityAndStatus() throws SQLException {
        repository.addProduct(product("D-401", "Milk", K2703107ProductCategory.DAIRY));

        assertTrue(repository.updateStock("D-401", 0, K2703107StockStatus.OUT_OF_STOCK));
        K2703107Product updated = repository.findById("D-401").orElseThrow();
        assertEquals(0, updated.stockQuantity());
        assertEquals(K2703107StockStatus.OUT_OF_STOCK, updated.stockStatus());
        assertFalse(repository.updateStock("missing", 1, K2703107StockStatus.IN_STOCK));
        assertThrows(IllegalArgumentException.class,
                () -> repository.updateStock("D-401", -1, K2703107StockStatus.LOW_STOCK));
    }

    private static K2703107Product product(
            String id, String name, K2703107ProductCategory category) {
        return new K2703107Product(id, name, category, new BigDecimal("250.00"), 5,
                K2703107StockStatus.IN_STOCK);
    }

    private K2703107Product productWithPrice(String price) {
        return new K2703107Product("PRICE", "Price test", K2703107ProductCategory.VEGETABLES,
                new BigDecimal(price), 1, K2703107StockStatus.IN_STOCK);
    }

}
