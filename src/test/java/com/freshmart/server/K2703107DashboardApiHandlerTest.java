package com.freshmart.server;

import com.freshmart.config.K2703107DatabaseInitializer;
import com.freshmart.model.K2703107Customer;
import com.freshmart.model.K2703107Order;
import com.freshmart.model.K2703107OrderBuilder;
import com.freshmart.model.K2703107Product;
import com.freshmart.model.K2703107ProductCategory;
import com.freshmart.model.K2703107StockStatus;
import com.freshmart.repository.K2703107CustomerRepository;
import com.freshmart.repository.K2703107ProductRepository;
import com.freshmart.service.K2703107OrderPlacementService;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ResourceLock(Resources.SYSTEM_PROPERTIES)
class K2703107DashboardApiHandlerTest {
    @TempDir
    Path temporaryDirectory;

    private String originalUserDirectory;
    private K2703107HttpServer server;
    private HttpClient client;

    @BeforeEach
    void setUp() throws Exception {
        originalUserDirectory = System.getProperty("user.dir");
        System.setProperty("user.dir", temporaryDirectory.toString());
        K2703107DatabaseInitializer.initialize();
        Path frontend = temporaryDirectory.resolve("frontend");
        Files.createDirectories(frontend);
        Files.writeString(frontend.resolve("index.html"), "<main>FreshMart</main>");
        server = new K2703107HttpServer(0, frontend);
        server.start();
        client = HttpClient.newHttpClient();
    }

    @AfterEach
    void tearDown() {
        if (server != null) server.close();
        if (originalUserDirectory == null) System.clearProperty("user.dir");
        else System.setProperty("user.dir", originalUserDirectory);
    }

    @Test
    void overviewReturnsDatabaseBackedCountsAndRecentInvoiceTotal() throws Exception {
        K2703107Customer customer;
        try (K2703107CustomerRepository customers = new K2703107CustomerRepository()) {
            customer = customers.registerCustomer(new K2703107Customer(
                    "NIC-DASHBOARD", "Dashboard Customer", "0771234567",
                    "Colombo", "dashboard@example.com"));
        }
        try (K2703107ProductRepository products = new K2703107ProductRepository()) {
            products.addProduct(product("VEG-1", K2703107ProductCategory.VEGETABLES,
                    "250.00", 20, K2703107StockStatus.IN_STOCK));
            products.addProduct(product("FRUIT-1", K2703107ProductCategory.FRUITS,
                    "100.00", 7, K2703107StockStatus.LOW_STOCK));
            products.addProduct(product("DAIRY-1", K2703107ProductCategory.DAIRY,
                    "450.00", 0, K2703107StockStatus.OUT_OF_STOCK));
        }

        var order = buildOrder(customer);
        try (K2703107OrderPlacementService placement = new K2703107OrderPlacementService()) {
            placement.placeOrder(order);
        }

        HttpResponse<String> response = getOverview();
        JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();

        assertEquals(200, response.statusCode());
        assertEquals(3, json.get("totalProducts").getAsLong());
        assertEquals(1, json.get("totalCustomers").getAsLong());
        assertEquals(1, json.get("totalOrders").getAsLong());
        assertEquals(17, json.get("totalInventoryQuantity").getAsLong());
        assertEquals(1, json.getAsJsonObject("productCountsByCategory")
                .get("VEGETABLES").getAsLong());
        assertEquals(1, json.getAsJsonObject("productCountsByStockStatus")
                .get("IN_STOCK").getAsLong());
        assertEquals(1, json.getAsJsonObject("productCountsByStockStatus")
                .get("LOW_STOCK").getAsLong());
        assertEquals(1, json.getAsJsonObject("productCountsByStockStatus")
                .get("OUT_OF_STOCK").getAsLong());
        assertEquals(1, json.getAsJsonObject("orderCountsByStatus")
                .get("PLACED").getAsLong());
        assertEquals(1, json.getAsJsonArray("recentOrders").size());
        JsonObject recent = json.getAsJsonArray("recentOrders").get(0).getAsJsonObject();
        assertEquals("Dashboard Customer", recent.get("customerName").getAsString());
        assertEquals("PLACED", recent.get("status").getAsString());
        assertTrue(recent.get("invoiceAvailable").getAsBoolean());
        assertEquals("2925.00", recent.get("finalAmount").getAsString());
    }

    @Test
    void emptyDatabaseReturnsActualZeroCountsAndAnEmptyRecentOrderList() throws Exception {
        HttpResponse<String> response = getOverview();
        JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();

        assertEquals(200, response.statusCode());
        assertEquals(0, json.get("totalProducts").getAsLong());
        assertEquals(0, json.get("totalCustomers").getAsLong());
        assertEquals(0, json.get("totalOrders").getAsLong());
        assertEquals(0, json.get("totalInventoryQuantity").getAsLong());
        assertTrue(json.getAsJsonArray("recentOrders").isEmpty());
        assertEquals(0, json.getAsJsonObject("orderCountsByStatus")
                .get("PLACED").getAsLong());
    }

    @Test
    void unsupportedMethodReturnsMethodNotAllowed() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(uri("/api/dashboard/overview"))
                .POST(HttpRequest.BodyPublishers.noBody()).build();
        HttpResponse<String> response = client.send(request,
                HttpResponse.BodyHandlers.ofString());

        assertEquals(405, response.statusCode());
        assertEquals("GET", response.headers().firstValue("Allow").orElse(""));
    }

    private K2703107Order buildOrder(K2703107Customer customer) throws Exception {
        try (Connection connection =
                     com.freshmart.config.K2703107DatabaseConfig.getConnection();
             K2703107CustomerRepository customers = new K2703107CustomerRepository(connection);
             K2703107ProductRepository products = new K2703107ProductRepository(connection)) {
            return new K2703107OrderBuilder(customers,
                    new com.freshmart.service.K2703107ProductCatalogue(products))
                    .customer(customer)
                    .addProduct(products.findById("VEG-1").orElseThrow(), 10)
                    .deliveryDate(LocalDate.now().plusDays(1))
                    .deliveryTimeSlot("09:00-12:00")
                    .build();
        }
    }

    private HttpResponse<String> getOverview() throws Exception {
        return client.send(HttpRequest.newBuilder(uri("/api/dashboard/overview"))
                        .GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create(server.applicationUrl() + path.substring(1));
    }

    private static K2703107Product product(
            String id,
            K2703107ProductCategory category,
            String price,
            int quantity,
            K2703107StockStatus status) {
        return new K2703107Product(id, id, category, new BigDecimal(price), quantity, status);
    }
}
