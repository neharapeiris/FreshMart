package com.freshmart.repository;

import com.freshmart.config.K2703107DatabaseInitializer;
import com.freshmart.config.K2703107DatabaseConfig;
import com.freshmart.model.K2703107Customer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@ResourceLock(Resources.SYSTEM_PROPERTIES)
class K2703107CustomerRepositoryTest {
    @TempDir
    Path temporaryDirectory;

    private String originalUserDirectory;
    private K2703107CustomerRepository repository;

    @BeforeEach
    void setUp() throws SQLException {
        originalUserDirectory = System.getProperty("user.dir");
        System.setProperty("user.dir", temporaryDirectory.toString());
        K2703107DatabaseInitializer.initialize();
        repository = new K2703107CustomerRepository();
    }

    @AfterEach
    void tearDown() throws SQLException {
        try {
            if (repository != null) {
                repository.close();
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
    void registersAndFindsCustomer() throws SQLException {
        K2703107Customer registered = repository.registerCustomer(customer(
                "200012345678", "Nimal Perera", "077 123 4567", "Colombo", "nimal@example.com"));

        assertTrue(registered.isRegistered());
        assertEquals(registered, repository.findById(registered.customerId()).orElseThrow());
        assertEquals(registered, repository.findByNic("200012345678").orElseThrow());
    }

    @Test
    void databaseRejectsDuplicateNic() throws SQLException {
        repository.registerCustomer(customer(
                "nic-a", "Nimal Perera", "077 123 4567", "Colombo", "nimal@example.com"));

        assertThrows(SQLException.class, () -> repository.registerCustomer(customer(
                "nic-a", "Another Person", "071 222 3344", "Kandy", "other@example.com")));
        assertThrows(SQLException.class, () -> repository.registerCustomer(customer(
                "NIC-A", "Third Person", "071 222 3344", "Kandy", "third@example.com")));
    }

    @Test
    void validatesMissingAndMalformedCustomerFields() {
        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> new K2703107Customer(
                        null, "Nimal Perera", "0771234567", "Colombo", "nimal@example.com")),
                () -> assertThrows(IllegalArgumentException.class, () -> new K2703107Customer(
                        "NIC-1", " ", "0771234567", "Colombo", "nimal@example.com")),
                () -> assertThrows(IllegalArgumentException.class, () -> new K2703107Customer(
                        "NIC-1", "Nimal Perera", "letters", "Colombo", "nimal@example.com")),
                () -> assertThrows(IllegalArgumentException.class, () -> new K2703107Customer(
                        "NIC-1", "Nimal Perera", "123", "Colombo", "nimal@example.com")),
                () -> assertThrows(IllegalArgumentException.class, () -> new K2703107Customer(
                        "NIC-1", "Nimal Perera", "0771234567", "Colombo", "not-an-email")),
                () -> assertThrows(IllegalArgumentException.class, () -> new K2703107Customer(
                        "NIC-1", "Nimal Perera", "0771234567", " ", "nimal@example.com")));
    }

    @Test
    void searchesByNicNameEmailAndContactNumber() throws SQLException {
        repository.registerCustomer(customer(
                "200012345678", "Nimal Perera", "077 123 4567", "Colombo", "nimal@example.com"));
        repository.registerCustomer(customer(
                "199912345678", "Amara Silva", "071 555 9900", "Galle", "amara@example.com"));

        assertEquals(1, repository.search("Nimal").size());
        assertEquals(1, repository.search("199912").size());
        assertEquals(1, repository.search("AMARA@").size());
        assertEquals(1, repository.search("555 9900").size());
        assertTrue(repository.search(" ").isEmpty());
    }

    @Test
    void updatesCustomerDetails() throws SQLException {
        K2703107Customer original = repository.registerCustomer(customer(
                "200012345678", "Nimal Perera", "077 123 4567", "Colombo", "nimal@example.com"));
        K2703107Customer updated = new K2703107Customer(original.customerId(),
                "200012345678", "Nimal P.", "077 999 1111", "Kandy", "nimal.p@example.com");

        assertTrue(repository.updateCustomer(updated));
        assertEquals(updated, repository.findById(original.customerId()).orElseThrow());
        assertFalse(repository.updateCustomer(new K2703107Customer(999,
                "NIC-999", "Missing", "071 123 4567", "Matara", "missing@example.com")));
        assertThrows(IllegalArgumentException.class,
                () -> repository.updateCustomer(customer(
                        "NIC-NEW", "Not Registered", "071 123 4567", "Matara", "new@example.com")));
    }

    @Test
    void listsCustomersByName() throws SQLException {
        repository.registerCustomer(customer(
                "NIC-1", "Nimal Perera", "077 123 4567", "Colombo", "nimal@example.com"));
        repository.registerCustomer(customer(
                "NIC-2", "Amara Silva", "071 555 9900", "Galle", "amara@example.com"));

        assertEquals(List.of("Amara Silva", "Nimal Perera"), repository.listCustomers().stream()
                .map(K2703107Customer::fullName).toList());
    }

    @Test
    void preventsRemovingCustomerWithOrderHistory() throws SQLException {
        K2703107Customer registered = repository.registerCustomer(customer(
                "NIC-ORDER", "Nimal Perera", "077 123 4567", "Colombo", "nimal@example.com"));
        try (Connection connection = K2703107DatabaseConfig.getConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     INSERT INTO orders
                         (customer_id, delivery_date, delivery_time_slot, order_status)
                     VALUES (?, '2026-12-20', '09:00-12:00', 'PLACED')
                     """)) {
            statement.setLong(1, registered.customerId());
            statement.executeUpdate();
        }

        assertThrows(SQLException.class,
                () -> repository.removeCustomer(registered.customerId()));
        assertTrue(repository.findById(registered.customerId()).isPresent());
    }

    @Test
    void removesCustomerWithoutOrderHistory() throws SQLException {
        K2703107Customer registered = repository.registerCustomer(customer(
                "NIC-NO-ORDER", "Nimal Perera", "077 123 4567", "Colombo", "nimal@example.com"));

        assertTrue(repository.removeCustomer(registered.customerId()));
        assertFalse(repository.removeCustomer(registered.customerId()));
        assertTrue(repository.findById(registered.customerId()).isEmpty());
    }

    private static K2703107Customer customer(
            String nic, String name, String contact, String address, String email) {
        return new K2703107Customer(nic, name, contact, address, email);
    }
}
