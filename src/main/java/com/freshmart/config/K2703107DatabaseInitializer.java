
package com.freshmart.config;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

public class K2703107DatabaseInitializer {

    public static void initialize() {

        try (Connection connection =
                     K2703107DatabaseConfig.getConnection();
             Statement statement = connection.createStatement()) {

            // Products
            statement.execute("""
                CREATE TABLE IF NOT EXISTS products (
                    product_id TEXT PRIMARY KEY,
                    product_name TEXT NOT NULL,
                    category TEXT NOT NULL CHECK (
                        category IN (
                            'VEGETABLES',
                            'FRUITS',
                            'DAIRY',
                            'HOUSEHOLD_ESSENTIALS'
                        )
                    ),
                    unit_price REAL NOT NULL CHECK (unit_price > 0),
                    stock_quantity INTEGER NOT NULL DEFAULT 0
                        CHECK (stock_quantity >= 0),
                    stock_status TEXT NOT NULL CHECK (
                        stock_status IN (
                            'IN_STOCK',
                            'LOW_STOCK',
                            'OUT_OF_STOCK'
                        )
                    ),
                    created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
            """);

            // Customers
            statement.execute("""
                CREATE TABLE IF NOT EXISTS customers (
                    customer_id INTEGER PRIMARY KEY AUTOINCREMENT,
                    nic TEXT NOT NULL UNIQUE,
                    full_name TEXT NOT NULL,
                    contact_number TEXT NOT NULL,
                    delivery_address TEXT NOT NULL,
                    email TEXT NOT NULL UNIQUE,
                    created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
            """);

            // Orders
            statement.execute("""
                CREATE TABLE IF NOT EXISTS orders (
                    order_id INTEGER PRIMARY KEY AUTOINCREMENT,
                    customer_id INTEGER NOT NULL,
                    delivery_date TEXT NOT NULL,
                    delivery_time_slot TEXT NOT NULL,
                    order_status TEXT NOT NULL CHECK (
                        order_status IN (
                            'PLACED',
                            'OUT_FOR_DELIVERY',
                            'DELIVERED',
                            'CANCELLED'
                        )
                    ),
                    created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,

                    FOREIGN KEY (customer_id)
                        REFERENCES customers(customer_id)
                )
            """);

            // Order items
            statement.execute("""
                CREATE TABLE IF NOT EXISTS order_items (
                    order_item_id INTEGER PRIMARY KEY AUTOINCREMENT,
                    order_id INTEGER NOT NULL,
                    product_id TEXT NOT NULL,
                    product_name TEXT NOT NULL,
                    category TEXT NOT NULL,
                    unit_price REAL NOT NULL,
                    quantity INTEGER NOT NULL CHECK (quantity > 0),

                    FOREIGN KEY (order_id)
                        REFERENCES orders(order_id)
                        ON DELETE CASCADE
                )
            """);

            // Invoices
            statement.execute("""
                CREATE TABLE IF NOT EXISTS invoices (
                    invoice_id INTEGER PRIMARY KEY AUTOINCREMENT,
                    invoice_number TEXT NOT NULL UNIQUE,
                    order_id INTEGER NOT NULL UNIQUE,
                    product_total REAL NOT NULL,
                    discount_amount REAL NOT NULL,
                    delivery_fee REAL NOT NULL,
                    tax_amount REAL NOT NULL,
                    final_amount REAL NOT NULL,
                    generated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,

                    FOREIGN KEY (order_id)
                        REFERENCES orders(order_id)
                )
            """);

            // Durable in-app notifications are committed with order status changes.
            statement.execute("""
                CREATE TABLE IF NOT EXISTS order_notifications (
                    notification_id INTEGER PRIMARY KEY AUTOINCREMENT,
                    order_id INTEGER NOT NULL,
                    customer_id INTEGER NOT NULL,
                    previous_status TEXT NOT NULL CHECK (
                        previous_status IN (
                            'PLACED',
                            'OUT_FOR_DELIVERY',
                            'DELIVERED',
                            'CANCELLED'
                        )
                    ),
                    new_status TEXT NOT NULL CHECK (
                        new_status IN (
                            'PLACED',
                            'OUT_FOR_DELIVERY',
                            'DELIVERED',
                            'CANCELLED'
                        )
                    ),
                    changed_at TEXT NOT NULL,

                    FOREIGN KEY (order_id)
                        REFERENCES orders(order_id)
                        ON DELETE CASCADE,
                    FOREIGN KEY (customer_id)
                        REFERENCES customers(customer_id)
                        ON DELETE CASCADE
                )
            """);

            // Database indexes
            statement.execute("""
                CREATE INDEX IF NOT EXISTS idx_products_category
                ON products(category)
            """);

            statement.execute("""
                CREATE INDEX IF NOT EXISTS idx_products_name
                ON products(product_name)
            """);

            statement.execute("""
                CREATE INDEX IF NOT EXISTS idx_orders_customer
                ON orders(customer_id)
            """);

            statement.execute("""
                CREATE INDEX IF NOT EXISTS idx_order_notifications_customer
                ON order_notifications(customer_id, notification_id)
            """);

            System.out.println("FreshMart database initialized successfully!");

        } catch (SQLException exception) {

            System.err.println(
                    "Database initialization failed: "
                            + exception.getMessage()
            );

            throw new IllegalStateException(
                    "Unable to initialize FreshMart database.",
                    exception
            );
        }
    }
}
