
package com.freshmart;

import com.freshmart.config.K2703107DatabaseConfig;
import com.freshmart.config.K2703107DatabaseInitializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@ResourceLock(Resources.SYSTEM_PROPERTIES)
class K2703107DatabaseTest {
    @TempDir
    Path temporaryDirectory;

    private String originalUserDirectory;

    @BeforeEach
    void useTemporaryDatabaseDirectory() {
        originalUserDirectory = System.getProperty("user.dir");
        System.setProperty("user.dir", temporaryDirectory.toString());
    }

    @AfterEach
    void restoreUserDirectory() {
        if (originalUserDirectory == null) {
            System.clearProperty("user.dir");
        } else {
            System.setProperty("user.dir", originalUserDirectory);
        }
    }

    @Test
    void databaseShouldInitializeSuccessfully() throws Exception {

        K2703107DatabaseInitializer.initialize();

        try (Connection connection =
                     K2703107DatabaseConfig.getConnection();
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery("""
                 SELECT name
                 FROM sqlite_master
                 WHERE type = 'table'
                 """)) {

            List<String> tables = new java.util.ArrayList<>();

            while (resultSet.next()) {
                tables.add(resultSet.getString("name"));
            }

            assertTrue(tables.contains("products"));
            assertTrue(tables.contains("customers"));
            assertTrue(tables.contains("orders"));
            assertTrue(tables.contains("order_items"));
            assertTrue(tables.contains("invoices"));
            assertTrue(tables.contains("invoice_items"));
            assertTrue(tables.contains("invoice_customer_details"));
            assertTrue(tables.contains("invoice_pricing_details"));
            assertTrue(tables.contains("invoice_category_amounts"));
            assertTrue(tables.contains("order_notifications"));
        }
    }

    @Test
    void migratesExistingNotificationsToSupportPlacementEventsAndMessages() throws Exception {
        K2703107DatabaseInitializer.initialize();
        long customerId;
        long orderId;
        try (Connection connection = K2703107DatabaseConfig.getConnection()) {
            try (PreparedStatement customer = connection.prepareStatement("""
                    INSERT INTO customers (nic, full_name, contact_number, delivery_address, email)
                    VALUES ('NIC-MIGRATION', 'Migration Customer', '0771234567', 'Colombo',
                            'migration@example.com')
                    """, Statement.RETURN_GENERATED_KEYS)) {
                customer.executeUpdate();
                try (ResultSet keys = customer.getGeneratedKeys()) {
                    assertTrue(keys.next());
                    customerId = keys.getLong(1);
                }
            }
            try (PreparedStatement order = connection.prepareStatement("""
                    INSERT INTO orders (customer_id, delivery_date, delivery_time_slot, order_status)
                    VALUES (?, '2026-12-20', '09:00-12:00', 'OUT_FOR_DELIVERY')
                    """, Statement.RETURN_GENERATED_KEYS)) {
                order.setLong(1, customerId);
                order.executeUpdate();
                try (ResultSet keys = order.getGeneratedKeys()) {
                    assertTrue(keys.next());
                    orderId = keys.getLong(1);
                }
            }
            try (Statement statement = connection.createStatement()) {
                statement.execute("DROP TABLE order_notifications");
                statement.execute("""
                        CREATE TABLE order_notifications (
                            notification_id INTEGER PRIMARY KEY AUTOINCREMENT,
                            order_id INTEGER NOT NULL,
                            customer_id INTEGER NOT NULL,
                            previous_status TEXT NOT NULL CHECK (previous_status IN (
                                'PLACED', 'OUT_FOR_DELIVERY', 'DELIVERED', 'CANCELLED'
                            )),
                            new_status TEXT NOT NULL CHECK (new_status IN (
                                'PLACED', 'OUT_FOR_DELIVERY', 'DELIVERED', 'CANCELLED'
                            )),
                            changed_at TEXT NOT NULL,
                            FOREIGN KEY (order_id) REFERENCES orders(order_id) ON DELETE CASCADE,
                            FOREIGN KEY (customer_id) REFERENCES customers(customer_id) ON DELETE CASCADE
                        )
                        """);
            }
            try (PreparedStatement notification = connection.prepareStatement("""
                    INSERT INTO order_notifications
                        (order_id, customer_id, previous_status, new_status, changed_at)
                    VALUES (?, ?, 'PLACED', 'OUT_FOR_DELIVERY', ?)
                    """)) {
                notification.setLong(1, orderId);
                notification.setLong(2, customerId);
                notification.setString(3, Instant.parse("2026-12-01T10:00:00Z").toString());
                notification.executeUpdate();
            }
        }

        K2703107DatabaseInitializer.initialize();

        try (Connection connection = K2703107DatabaseConfig.getConnection();
             Statement statement = connection.createStatement();
             ResultSet notification = statement.executeQuery("""
                     SELECT previous_status, new_status, changed_at, message
                     FROM order_notifications WHERE order_id = """ + orderId)) {
            assertTrue(notification.next());
            assertEquals("PLACED", notification.getString("previous_status"));
            assertEquals("OUT_FOR_DELIVERY", notification.getString("new_status"));
            assertEquals("2026-12-01T10:00:00Z", notification.getString("changed_at"));
            assertTrue(notification.getString("message").contains("out for delivery"));
        }
        try (Connection connection = K2703107DatabaseConfig.getConnection();
             Statement statement = connection.createStatement();
             ResultSet columns = statement.executeQuery("PRAGMA table_info(order_notifications)")) {
            boolean nullablePreviousStatus = false;
            boolean hasMessage = false;
            while (columns.next()) {
                if ("previous_status".equals(columns.getString("name"))) {
                    nullablePreviousStatus = columns.getInt("notnull") == 0;
                }
                if ("message".equals(columns.getString("name"))) hasMessage = true;
            }
            assertTrue(nullablePreviousStatus);
            assertTrue(hasMessage);
        }
    }
}
