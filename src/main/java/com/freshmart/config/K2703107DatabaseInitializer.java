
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

            // Immutable invoice snapshots keep billing details after catalogue/account edits.
            statement.execute("""
                CREATE TABLE IF NOT EXISTS invoice_customer_details (
                    invoice_id INTEGER PRIMARY KEY,
                    customer_id INTEGER NOT NULL,
                    nic TEXT NOT NULL,
                    full_name TEXT NOT NULL,
                    contact_number TEXT NOT NULL,
                    delivery_address TEXT NOT NULL,
                    email TEXT NOT NULL,
                    FOREIGN KEY (invoice_id) REFERENCES invoices(invoice_id) ON DELETE CASCADE,
                    FOREIGN KEY (customer_id) REFERENCES customers(customer_id)
                )
            """);

            statement.execute("""
                CREATE TABLE IF NOT EXISTS invoice_pricing_details (
                    invoice_id INTEGER PRIMARY KEY,
                    product_total TEXT NOT NULL,
                    discount_amount TEXT NOT NULL,
                    delivery_fee TEXT NOT NULL,
                    tax_amount TEXT NOT NULL,
                    minimum_order_value TEXT NOT NULL,
                    final_amount TEXT NOT NULL,
                    FOREIGN KEY (invoice_id) REFERENCES invoices(invoice_id) ON DELETE CASCADE
                )
            """);

            statement.execute("""
                CREATE TABLE IF NOT EXISTS invoice_items (
                    invoice_item_id INTEGER PRIMARY KEY AUTOINCREMENT,
                    invoice_id INTEGER NOT NULL,
                    product_id TEXT NOT NULL,
                    product_name TEXT NOT NULL,
                    category TEXT NOT NULL CHECK (category IN (
                        'VEGETABLES', 'FRUITS', 'DAIRY', 'HOUSEHOLD_ESSENTIALS'
                    )),
                    unit_price TEXT NOT NULL,
                    quantity INTEGER NOT NULL CHECK (quantity > 0),
                    product_subtotal TEXT NOT NULL,
                    FOREIGN KEY (invoice_id) REFERENCES invoices(invoice_id) ON DELETE CASCADE
                )
            """);

            statement.execute("""
                CREATE TABLE IF NOT EXISTS invoice_category_amounts (
                    invoice_id INTEGER NOT NULL,
                    category TEXT NOT NULL CHECK (category IN (
                        'VEGETABLES', 'FRUITS', 'DAIRY', 'HOUSEHOLD_ESSENTIALS'
                    )),
                    product_total TEXT NOT NULL,
                    discount_amount TEXT NOT NULL,
                    tax_amount TEXT NOT NULL,
                    PRIMARY KEY (invoice_id, category),
                    FOREIGN KEY (invoice_id) REFERENCES invoices(invoice_id) ON DELETE CASCADE
                )
            """);

            // Durable in-app notifications are committed with order status changes.
            statement.execute("""
                CREATE TABLE IF NOT EXISTS order_notifications (
                    notification_id INTEGER PRIMARY KEY AUTOINCREMENT,
                    order_id INTEGER NOT NULL,
                    customer_id INTEGER NOT NULL,
                    previous_status TEXT CHECK (
                        previous_status IS NULL OR previous_status IN (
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
                    message TEXT NOT NULL CHECK (length(trim(message)) > 0),

                    FOREIGN KEY (order_id)
                        REFERENCES orders(order_id)
                        ON DELETE CASCADE,
                    FOREIGN KEY (customer_id)
                        REFERENCES customers(customer_id)
                        ON DELETE CASCADE
                )
            """);
            migrateOrderNotifications(connection);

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
                ON order_notifications(customer_id, changed_at DESC, notification_id DESC)
            """);

            statement.execute("""
                CREATE UNIQUE INDEX IF NOT EXISTS idx_order_notifications_order_status
                ON order_notifications(order_id, new_status)
            """);

            statement.execute("""
                CREATE INDEX IF NOT EXISTS idx_invoices_customer
                ON invoice_customer_details(customer_id, invoice_id)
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

    /** Upgrades notification rows created before optional prior status and messages. */
    private static void migrateOrderNotifications(Connection connection) throws SQLException {
        boolean previousStatusRequired = false;
        boolean hasMessage = false;
        try (Statement statement = connection.createStatement();
             java.sql.ResultSet columns = statement.executeQuery(
                     "PRAGMA table_info(order_notifications)")) {
            while (columns.next()) {
                String name = columns.getString("name");
                if ("previous_status".equals(name)) {
                    previousStatusRequired = columns.getInt("notnull") == 1;
                } else if ("message".equals(name)) {
                    hasMessage = true;
                }
            }
        }
        if (!previousStatusRequired && hasMessage) return;

        boolean restoreAutoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE order_notifications_migration (
                        notification_id INTEGER PRIMARY KEY AUTOINCREMENT,
                        order_id INTEGER NOT NULL,
                        customer_id INTEGER NOT NULL,
                        previous_status TEXT CHECK (previous_status IS NULL OR previous_status IN (
                            'PLACED', 'OUT_FOR_DELIVERY', 'DELIVERED', 'CANCELLED'
                        )),
                        new_status TEXT NOT NULL CHECK (new_status IN (
                            'PLACED', 'OUT_FOR_DELIVERY', 'DELIVERED', 'CANCELLED'
                        )),
                        changed_at TEXT NOT NULL,
                        message TEXT NOT NULL CHECK (length(trim(message)) > 0),
                        FOREIGN KEY (order_id) REFERENCES orders(order_id) ON DELETE CASCADE,
                        FOREIGN KEY (customer_id) REFERENCES customers(customer_id) ON DELETE CASCADE
                    )
                    """);
            String messageExpression = hasMessage ? "message" : "CASE new_status "
                    + "WHEN 'PLACED' THEN 'Your order #' || order_id || ' has been placed successfully.' "
                    + "WHEN 'OUT_FOR_DELIVERY' THEN 'Your order #' || order_id || ' is out for delivery.' "
                    + "WHEN 'DELIVERED' THEN 'Your order #' || order_id || ' has been delivered.' "
                    + "WHEN 'CANCELLED' THEN 'Your order #' || order_id || ' has been cancelled.' END";
            statement.execute("""
                    INSERT INTO order_notifications_migration
                        (notification_id, order_id, customer_id, previous_status,
                         new_status, changed_at, message)
                    SELECT notification_id, order_id, customer_id, previous_status,
                           new_status, changed_at, %s
                    FROM order_notifications
                    """.formatted(messageExpression));
            statement.execute("DROP TABLE order_notifications");
            statement.execute("ALTER TABLE order_notifications_migration "
                    + "RENAME TO order_notifications");
            connection.commit();
        } catch (SQLException failure) {
            try {
                connection.rollback();
            } catch (SQLException rollbackFailure) {
                failure.addSuppressed(rollbackFailure);
            }
            throw failure;
        } finally {
            if (restoreAutoCommit && !connection.isClosed()) {
                connection.setAutoCommit(true);
            }
        }
    }
}
