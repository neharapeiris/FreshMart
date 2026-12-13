package com.freshmart.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

@ResourceLock(Resources.SYSTEM_PROPERTIES)
class K2703107MonetaryMigrationTest {
    @TempDir
    Path temporaryDirectory;

    private String originalUserDirectory;

    @BeforeEach
    void setUp() {
        originalUserDirectory = System.getProperty("user.dir");
        System.setProperty("user.dir", temporaryDirectory.toString());
    }

    @AfterEach
    void tearDown() {
        if (originalUserDirectory == null) System.clearProperty("user.dir");
        else System.setProperty("user.dir", originalUserDirectory);
    }

    @Test
    void migratesLegacyRealValuesToDecimalTextWithoutLosingRowsOrReferences()
            throws Exception {
        K2703107DatabaseInitializer.initialize();
        try (Connection connection = K2703107DatabaseConfig.getConnection();
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    INSERT INTO customers (nic, full_name, contact_number, delivery_address, email)
                    VALUES ('MIG-NIC', 'Migration Customer', '0770000000', 'Test address', 'migrate@example.com')
                    """);
            statement.executeUpdate("""
                    INSERT INTO orders (customer_id, delivery_date, delivery_time_slot, order_status)
                    VALUES (1, '2027-01-01', 'Morning', 'PLACED')
                    """);
            statement.executeUpdate("""
                    INSERT INTO products (product_id, product_name, category, unit_price,
                                          stock_quantity, stock_status)
                    VALUES ('MIG-P', 'Legacy product', 'VEGETABLES', '2000.01', 2, 'IN_STOCK')
                    """);
            statement.executeUpdate("""
                    INSERT INTO order_items (order_id, product_id, product_name, category, unit_price, quantity)
                    VALUES (1, 'MIG-P', 'Legacy product', 'VEGETABLES', '2000.01', 1)
                    """);
            statement.executeUpdate("""
                    INSERT INTO invoices (invoice_number, order_id, product_total, discount_amount,
                                          delivery_fee, tax_amount, final_amount)
                    VALUES ('MIG-INV', 1, '2000.01', '0', '300', '100.01', '2400.02')
                    """);
            statement.executeUpdate("""
                    INSERT INTO invoice_items
                        (invoice_id, product_id, product_name, category, unit_price, quantity, product_subtotal)
                    VALUES (1, 'MIG-P', 'Legacy product snapshot', 'VEGETABLES',
                            '2000.005', 1, '2000.01')
                    """);

            statement.execute("PRAGMA foreign_keys = OFF");
            statement.execute("""
                    CREATE TABLE products_legacy (
                        product_id TEXT PRIMARY KEY, product_name TEXT NOT NULL, category TEXT NOT NULL,
                        unit_price REAL NOT NULL, stock_quantity INTEGER NOT NULL,
                        stock_status TEXT NOT NULL, created_at TEXT NOT NULL)
                    """);
            statement.execute("""
                    INSERT INTO products_legacy
                    SELECT product_id, product_name, category, CAST(unit_price AS REAL),
                           stock_quantity, stock_status, created_at FROM products
                    """);
            statement.execute("DROP TABLE products");
            statement.execute("ALTER TABLE products_legacy RENAME TO products");
            statement.executeUpdate("UPDATE products SET unit_price = 2000.005 WHERE product_id = 'MIG-P'");

            statement.execute("""
                    CREATE TABLE order_items_legacy (
                        order_item_id INTEGER PRIMARY KEY AUTOINCREMENT, order_id INTEGER NOT NULL,
                        product_id TEXT NOT NULL, product_name TEXT NOT NULL, category TEXT NOT NULL,
                        unit_price REAL NOT NULL, quantity INTEGER NOT NULL,
                        FOREIGN KEY (order_id) REFERENCES orders(order_id) ON DELETE CASCADE)
                    """);
            statement.execute("""
                    INSERT INTO order_items_legacy
                    SELECT order_item_id, order_id, product_id, product_name, category,
                           CAST(unit_price AS REAL), quantity FROM order_items
                    """);
            statement.execute("DROP TABLE order_items");
            statement.execute("ALTER TABLE order_items_legacy RENAME TO order_items");
            statement.executeUpdate("UPDATE order_items SET unit_price = 2000.005 WHERE product_id = 'MIG-P'");

            statement.execute("""
                    CREATE TABLE invoices_legacy (
                        invoice_id INTEGER PRIMARY KEY AUTOINCREMENT,
                        invoice_number TEXT NOT NULL UNIQUE, order_id INTEGER NOT NULL UNIQUE,
                        product_total REAL NOT NULL, discount_amount REAL NOT NULL,
                        delivery_fee REAL NOT NULL, tax_amount REAL NOT NULL, final_amount REAL NOT NULL,
                        generated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
                        FOREIGN KEY (order_id) REFERENCES orders(order_id))
                    """);
            statement.execute("""
                    INSERT INTO invoices_legacy
                    SELECT invoice_id, invoice_number, order_id, CAST(product_total AS REAL),
                           CAST(discount_amount AS REAL), CAST(delivery_fee AS REAL),
                           CAST(tax_amount AS REAL), CAST(final_amount AS REAL), generated_at
                    FROM invoices
                    """);
            statement.execute("DROP TABLE invoices");
            statement.execute("ALTER TABLE invoices_legacy RENAME TO invoices");
            statement.execute("PRAGMA foreign_keys = ON");
        }

        K2703107DatabaseInitializer.initialize();

        try (Connection connection = K2703107DatabaseConfig.getConnection();
             Statement statement = connection.createStatement()) {
            try (var result = statement.executeQuery("""
                    SELECT typeof(p.unit_price) AS product_type, p.unit_price AS product_price,
                           typeof(oi.unit_price) AS order_type, oi.unit_price AS order_price,
                           typeof(i.product_total) AS invoice_type, i.product_total AS invoice_total,
                           p.product_name, oi.order_id, i.invoice_number,
                           ii.unit_price AS historical_unit_price,
                           ii.product_subtotal AS historical_line_total
                    FROM products p JOIN order_items oi ON oi.product_id = p.product_id
                         JOIN invoices i ON i.order_id = oi.order_id
                         JOIN invoice_items ii ON ii.invoice_id = i.invoice_id
                    WHERE p.product_id = 'MIG-P'
                    """)) {
                assertEquals(true, result.next());
                assertEquals("text", result.getString("product_type"));
                assertEquals("2000.01", result.getString("product_price"));
                assertEquals("text", result.getString("order_type"));
                assertEquals("2000.01", result.getString("order_price"));
                assertEquals("text", result.getString("invoice_type"));
                assertEquals("2000.01", result.getString("invoice_total"));
                assertEquals("Legacy product", result.getString("product_name"));
                assertEquals(1, result.getLong("order_id"));
                assertEquals("MIG-INV", result.getString("invoice_number"));
                assertEquals("2000.005", result.getString("historical_unit_price"));
                assertEquals("2000.01", result.getString("historical_line_total"));
            }
            try (var violations = statement.executeQuery("PRAGMA foreign_key_check")) {
                assertFalse(violations.next());
            }
        }
    }
}
