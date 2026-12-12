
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
import java.sql.ResultSet;
import java.sql.Statement;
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
}
