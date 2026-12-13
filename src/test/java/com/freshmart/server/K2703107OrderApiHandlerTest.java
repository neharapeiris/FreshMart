package com.freshmart.server;

import com.freshmart.config.K2703107DatabaseInitializer;
import com.freshmart.config.K2703107DatabaseConfig;
import com.freshmart.model.K2703107Customer;
import com.freshmart.model.K2703107OrderStatus;
import com.freshmart.model.K2703107Product;
import com.freshmart.model.K2703107ProductCategory;
import com.freshmart.model.K2703107StockStatus;
import com.freshmart.repository.K2703107CustomerRepository;
import com.freshmart.repository.K2703107NotificationRepository;
import com.freshmart.repository.K2703107InvoiceRepository;
import com.freshmart.repository.K2703107OrderRepository;
import com.freshmart.repository.K2703107ProductRepository;
import com.google.gson.JsonArray;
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
import java.sql.SQLException;
import java.sql.Connection;
import java.sql.Statement;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ResourceLock(Resources.SYSTEM_PROPERTIES)
class K2703107OrderApiHandlerTest {
    @TempDir
    Path temporaryDirectory;

    private String originalUserDirectory;
    private K2703107CustomerRepository customerRepository;
    private K2703107ProductRepository productRepository;
    private K2703107HttpServer server;
    private HttpClient client;
    private K2703107Customer customer;
    private K2703107Customer otherCustomer;

    @BeforeEach
    void setUp() throws Exception {
        originalUserDirectory = System.getProperty("user.dir");
        System.setProperty("user.dir", temporaryDirectory.toString());
        K2703107DatabaseInitializer.initialize();
        customerRepository = new K2703107CustomerRepository();
        productRepository = new K2703107ProductRepository();
        customer = registerCustomer("ORDER-NIC-1", "order-one@example.com");
        otherCustomer = registerCustomer("ORDER-NIC-2", "order-two@example.com");
        product("VEG-ORDER", "Carrot", K2703107ProductCategory.VEGETABLES,
                "2000.00", 8, K2703107StockStatus.IN_STOCK);
        product("DAIRY-ORDER", "Milk", K2703107ProductCategory.DAIRY,
                "3000.00", 4, K2703107StockStatus.IN_STOCK);
        product("VEG-LOW", "Small carrot pack", K2703107ProductCategory.VEGETABLES,
                "1999.99", 5, K2703107StockStatus.IN_STOCK);
        product("DAIRY-OUT", "Unavailable milk", K2703107ProductCategory.DAIRY,
                "3000.00", 0, K2703107StockStatus.OUT_OF_STOCK);

        Path frontend = temporaryDirectory.resolve("frontend");
        Files.createDirectories(frontend);
        Files.writeString(frontend.resolve("index.html"), "<main>test</main>");
        server = new K2703107HttpServer(0, frontend);
        server.start();
        client = HttpClient.newHttpClient();
    }

    @AfterEach
    void tearDown() throws SQLException {
        try {
            if (server != null) server.close();
            if (productRepository != null) productRepository.close();
            if (customerRepository != null) customerRepository.close();
        } finally {
            if (originalUserDirectory == null) System.clearProperty("user.dir");
            else System.setProperty("user.dir", originalUserDirectory);
        }
    }

    @Test
    void placesOrderUsesDatabasePricesDeductsStockAndReturnsPricing() throws Exception {
        HttpResponse<String> response = request("POST", "/api/orders",
                orderJson(customer.customerId(), "VEG-ORDER", 2, futureDate(), "Morning"));

        assertEquals(201, response.statusCode());
        JsonObject order = jsonObject(response).getAsJsonObject("order");
        assertEquals("PLACED", order.get("status").getAsString());
        assertEquals(2000.00, order.getAsJsonArray("items").get(0).getAsJsonObject()
                .get("unitPrice").getAsDouble());
        assertTrue(order.has("orderDate"));
        assertEquals(4000.00, jsonObject(response).getAsJsonObject("pricing")
                .get("productTotal").getAsDouble());
        assertEquals(6, productRepository.findById("VEG-ORDER").orElseThrow().stockQuantity());
    }

    @Test
    void quotesUseStrategyPricingWithoutDeductingStock() throws Exception {
        HttpResponse<String> response = request("POST", "/api/orders/quote",
                orderJson(customer.customerId(), "VEG-ORDER", 1, futureDate(), "Morning"));

        assertEquals(200, response.statusCode());
        JsonObject pricing = jsonObject(response);
        assertEquals(2000.00, pricing.get("productTotal").getAsDouble());
        assertEquals(300.00, pricing.get("deliveryFee").getAsDouble());
        assertEquals(0, pricing.get("discountTotal").getAsDouble());
        assertEquals(8, productRepository.findById("VEG-ORDER").orElseThrow().stockQuantity());
    }

    @Test
    void validatesCustomerItemsDateTimeMinimumAndSubmittedPriceFields() throws Exception {
        assertEquals(404, request("POST", "/api/orders",
                orderJson(9999, "VEG-ORDER", 1, futureDate(), "Morning")).statusCode());
        assertEquals(400, request("POST", "/api/orders", """
                {"customerId":1,"items":[],"deliveryDate":"2026-12-20","deliveryTimeSlot":"AM"}
                """).statusCode());
        assertEquals(400, request("POST", "/api/orders",
                orderJson(customer.customerId(), "VEG-ORDER", 0, futureDate(), "Morning"))
                .statusCode());
        assertEquals(400, request("POST", "/api/orders",
                orderJson(customer.customerId(), "VEG-ORDER", 1, LocalDate.now().toString(), "Morning"))
                .statusCode());
        assertEquals(400, request("POST", "/api/orders",
                orderJson(customer.customerId(), "VEG-ORDER", 1, futureDate(), ""))
                .statusCode());
        assertEquals(400, request("POST", "/api/orders", """
                {"customerId":1,"items":[{"productId":"VEG-LOW","quantity":1}],
                 "deliveryDate":"%s","deliveryTimeSlot":"Morning"}
                """.formatted(futureDate())).statusCode());
        assertEquals(400, request("POST", "/api/orders", """
                {"customerId":1,"items":[{"productId":"VEG-ORDER","quantity":1,"unitPrice":0}],
                 "deliveryDate":"%s","deliveryTimeSlot":"Morning"}
                """.formatted(futureDate())).statusCode());
    }

    @Test
    void rejectsMissingUnavailableAndInsufficientProducts() throws Exception {
        assertEquals(404, request("POST", "/api/orders",
                orderJson(customer.customerId(), "MISSING", 1, futureDate(), "Morning"))
                .statusCode());
        assertEquals(409, request("POST", "/api/orders",
                orderJson(customer.customerId(), "DAIRY-OUT", 1, futureDate(), "Morning"))
                .statusCode());
        HttpResponse<String> insufficient = request("POST", "/api/orders",
                orderJson(customer.customerId(), "DAIRY-ORDER", 5, futureDate(), "Morning"));
        assertEquals(409, insufficient.statusCode());
        assertTrue(jsonObject(insufficient).get("error").getAsString()
                .contains("exceeds available stock"));
    }

    @Test
    void listsDetailsAndCustomerHistoryWithOrderSnapshot() throws Exception {
        long orderId = placeOrder(customer.customerId(), "DAIRY-ORDER", 1);
        HttpResponse<String> all = request("GET", "/api/orders", null);
        HttpResponse<String> filtered = request("GET", "/api/orders?status=PLACED", null);
        HttpResponse<String> details = request("GET", "/api/orders/" + orderId, null);
        HttpResponse<String> history = request(
                "GET", "/api/customers/" + customer.customerId() + "/orders", null);

        assertEquals(200, all.statusCode());
        assertEquals(1, jsonArray(all).size());
        assertEquals(1, jsonArray(filtered).size());
        assertEquals(orderId, jsonObject(details).getAsJsonObject("order")
                .get("orderId").getAsLong());
        assertEquals(1, jsonArray(history).size());
        assertEquals(customer.customerId(), jsonArray(history).get(0).getAsJsonObject()
                .getAsJsonObject("order").getAsJsonObject("customer")
                .get("customerId").getAsLong());
        assertEquals(404, request("GET", "/api/customers/99999/orders", null).statusCode());
    }

    @Test
    void statusTransitionsPersistAndCreateNotifications() throws Exception {
        long orderId = placeOrder(customer.customerId(), "VEG-ORDER", 1);
        HttpResponse<String> dispatched = request("PATCH", "/api/orders/" + orderId + "/status",
                "{\"status\":\"OUT_FOR_DELIVERY\"}");
        assertEquals(200, dispatched.statusCode());
        assertEquals("OUT_FOR_DELIVERY", jsonObject(dispatched).getAsJsonObject("order")
                .get("status").getAsString());
        try (K2703107NotificationRepository notifications = new K2703107NotificationRepository()) {
            var customerNotifications = notifications.findByCustomerId(customer.customerId());
            assertEquals(2, customerNotifications.size());
            assertEquals(K2703107OrderStatus.OUT_FOR_DELIVERY,
                    customerNotifications.get(0).newStatus());
            assertEquals(K2703107OrderStatus.PLACED,
                    customerNotifications.get(1).newStatus());
        }
        assertEquals(409, request("PATCH", "/api/orders/" + orderId + "/status",
                "{\"status\":\"CANCELLED\"}").statusCode());
        assertEquals(200, request("PATCH", "/api/orders/" + orderId + "/status",
                "{\"status\":\"DELIVERED\"}").statusCode());
        try (K2703107NotificationRepository notifications = new K2703107NotificationRepository()) {
            assertEquals(3, notifications.findByCustomerId(customer.customerId()).size());
        }
        assertEquals(409, request("PATCH", "/api/orders/" + orderId + "/status",
                "{\"status\":\"PLACED\"}").statusCode());
    }

    @Test
    void customerCanCancelOwnPlacedOrderOnly() throws Exception {
        long orderId = placeOrder(customer.customerId(), "VEG-ORDER", 1);
        assertEquals(403, request("POST", "/api/orders/" + orderId + "/cancel",
                "{\"customerId\":%d}".formatted(otherCustomer.customerId())).statusCode());
        HttpResponse<String> cancelled = request("POST", "/api/orders/" + orderId + "/cancel",
                "{\"customerId\":%d}".formatted(customer.customerId()));
        assertEquals(200, cancelled.statusCode());
        assertEquals("CANCELLED", jsonObject(cancelled).getAsJsonObject("order")
                .get("status").getAsString());
        assertEquals(409, request("POST", "/api/orders/" + orderId + "/cancel",
                "{\"customerId\":%d}".formatted(customer.customerId())).statusCode());
    }

    @Test
    void invoiceEndpointsReturnStoredSnapshotsAndCustomerInvoiceHistory() throws Exception {
        productRepository.addProduct(new K2703107Product(
                "INVOICE-VEG", "Invoice Carrots", K2703107ProductCategory.VEGETABLES,
                new BigDecimal("12000.00"), 5, K2703107StockStatus.IN_STOCK));
        long orderId = placeOrder(customer.customerId(), "INVOICE-VEG", 1);

        HttpResponse<String> byOrder = request("GET", "/api/orders/" + orderId + "/invoice", null);
        assertEquals(200, byOrder.statusCode(), byOrder.body());
        JsonObject invoice = jsonObject(byOrder);
        long invoiceId = invoice.get("invoiceId").getAsLong();
        assertEquals(orderId, invoice.get("orderId").getAsLong());
        assertEquals("Invoice Carrots", invoice.getAsJsonArray("items").get(0)
                .getAsJsonObject().get("productName").getAsString());
        assertEquals(12000.00, invoice.get("productTotal").getAsDouble());
        assertEquals(600.00, invoice.get("discountAmount").getAsDouble());
        assertEquals(300.00, invoice.get("deliveryFee").getAsDouble());
        assertEquals(570.00, invoice.get("taxAmount").getAsDouble());
        assertEquals(12270.00, invoice.get("finalAmount").getAsDouble());
        assertEquals(200, request("GET", "/api/invoices/" + invoiceId, null).statusCode());
        HttpResponse<String> history = request(
                "GET", "/api/customers/" + customer.customerId() + "/invoices", null);
        assertEquals(200, history.statusCode());
        assertEquals(1, jsonArray(history).size());

        productRepository.updateProduct(new K2703107Product(
                "INVOICE-VEG", "Changed Carrots", K2703107ProductCategory.VEGETABLES,
                new BigDecimal("15000.00"), 4, K2703107StockStatus.IN_STOCK));
        customerRepository.updateCustomer(new K2703107Customer(
                customer.customerId(), customer.nic(), "Changed Customer", customer.contactNumber(),
                "Changed address", customer.email()));
        JsonObject historical = jsonObject(request("GET", "/api/invoices/" + invoiceId, null));
        assertEquals("Invoice Carrots", historical.getAsJsonArray("items").get(0)
                .getAsJsonObject().get("productName").getAsString());
        assertEquals("Order Customer", historical.get("customerName").getAsString());
        assertEquals(12000.00, historical.get("productTotal").getAsDouble());
    }

    @Test
    void persistedInvoiceLineAmountsReconcileWithDecimalProductTotal() throws Exception {
        product("CENT-1", "Cent product one", K2703107ProductCategory.VEGETABLES,
                "2000.01", 3, K2703107StockStatus.IN_STOCK);
        product("CENT-2", "Cent product two", K2703107ProductCategory.VEGETABLES,
                "2000.02", 3, K2703107StockStatus.IN_STOCK);
        HttpResponse<String> placed = request("POST", "/api/orders", """
                {"customerId":%d,"items":[
                  {"productId":"CENT-1","quantity":1},
                  {"productId":"CENT-2","quantity":1}],
                 "deliveryDate":"%s","deliveryTimeSlot":"Morning"}
                """.formatted(customer.customerId(), futureDate()));
        assertEquals(201, placed.statusCode(), placed.body());
        long orderId = jsonObject(placed).getAsJsonObject("order").get("orderId").getAsLong();

        JsonObject invoice = jsonObject(request("GET", "/api/orders/" + orderId + "/invoice", null));
        BigDecimal linesTotal = BigDecimal.ZERO;
        for (var line : invoice.getAsJsonArray("items")) {
            JsonObject item = line.getAsJsonObject();
            BigDecimal unitPrice = item.get("unitPrice").getAsBigDecimal();
            int quantity = item.get("quantity").getAsInt();
            BigDecimal lineTotal = item.get("productSubtotal").getAsBigDecimal();
            assertEquals(0, unitPrice.multiply(BigDecimal.valueOf(quantity)).compareTo(lineTotal));
            linesTotal = linesTotal.add(lineTotal);
        }

        assertEquals(0, new BigDecimal("4000.03").compareTo(linesTotal));
        assertEquals(0, linesTotal.compareTo(invoice.get("productTotal").getAsBigDecimal()));
        assertEquals(0, new BigDecimal("300.00").compareTo(invoice.get("deliveryFee").getAsBigDecimal()));
        assertEquals(0, new BigDecimal("200.00").compareTo(invoice.get("taxAmount").getAsBigDecimal()));
        assertEquals(0, new BigDecimal("4500.03").compareTo(invoice.get("finalAmount").getAsBigDecimal()));
    }

    @Test
    void invoiceIsCreatedInsidePlacementTransactionAndDuplicateIsRejected() throws Exception {
        long orderId = placeOrder(customer.customerId(), "VEG-ORDER", 1);
        try (K2703107InvoiceRepository repository = new K2703107InvoiceRepository()) {
            assertTrue(repository.findByOrderId(orderId).isPresent());
        }
        try (Connection connection = K2703107DatabaseConfig.getConnection();
             K2703107InvoiceRepository repository = new K2703107InvoiceRepository(connection);
             K2703107OrderRepository orders = new K2703107OrderRepository(connection)) {
            connection.setAutoCommit(false);
            var savedOrder = orders.findById(orderId).orElseThrow();
            var duplicate = new com.freshmart.service.K2703107InvoiceService().generate(savedOrder);
            assertThrows(SQLException.class, () -> repository.save(duplicate));
            connection.rollback();
        }
    }

    @Test
    void invoiceItemFailureRollsBackOrderAndStock() throws Exception {
        try (Connection connection = K2703107DatabaseConfig.getConnection();
             Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TRIGGER fail_invoice_item_insert
                    BEFORE INSERT ON invoice_items
                    BEGIN SELECT RAISE(ABORT, 'simulated invoice item failure'); END
                    """);
        }
        HttpResponse<String> response = request("POST", "/api/orders",
                orderJson(customer.customerId(), "VEG-ORDER", 1, futureDate(), "Morning"));
        assertEquals(500, response.statusCode());
        assertEquals(8, productRepository.findById("VEG-ORDER").orElseThrow().stockQuantity());
        assertEquals(200, request("GET", "/api/orders", null).statusCode());
        assertEquals(0, jsonArray(request("GET", "/api/orders", null)).size());
    }

    @Test
    void invoiceRoutesRejectInvalidAndMissingIds() throws Exception {
        assertEquals(400, request("GET", "/api/invoices/invalid", null).statusCode());
        assertEquals(404, request("GET", "/api/invoices/999", null).statusCode());
        assertEquals(404, request("GET", "/api/orders/999/invoice", null).statusCode());
        assertEquals(404, request("GET", "/api/customers/999/invoices", null).statusCode());
    }

    @Test
    void rejectsMalformedAndInvalidStatusRequests() throws Exception {
        assertEquals(400, request("POST", "/api/orders", "{").statusCode());
        assertEquals(400, request("GET", "/api/orders/not-an-id", null).statusCode());
        assertEquals(400, request("PATCH", "/api/orders/1/status",
                "{\"status\":\"NOT_A_STATUS\"}").statusCode());
        assertEquals(404, request("GET", "/api/orders/999", null).statusCode());
    }

    private long placeOrder(long customerId, String productId, int quantity) throws Exception {
        HttpResponse<String> response = request("POST", "/api/orders",
                orderJson(customerId, productId, quantity, futureDate(), "Morning"));
        assertEquals(201, response.statusCode(), response.body());
        return jsonObject(response).getAsJsonObject("order").get("orderId").getAsLong();
    }

    private K2703107Customer registerCustomer(String nic, String email) throws SQLException {
        return customerRepository.registerCustomer(new K2703107Customer(
                nic, "Order Customer", "077 123 4567", "Colombo", email));
    }

    private void product(String id, String name, K2703107ProductCategory category,
                         String price, int stock, K2703107StockStatus status) throws SQLException {
        productRepository.addProduct(new K2703107Product(
                id, name, category, new BigDecimal(price), stock, status));
    }

    private String futureDate() {
        return LocalDate.now().plusDays(1).toString();
    }

    private String orderJson(long customerId, String productId, int quantity,
                             String deliveryDate, String timeSlot) {
        return """
                {"customerId":%d,"items":[{"productId":"%s","quantity":%d}],
                 "deliveryDate":"%s","deliveryTimeSlot":"%s"}
                """.formatted(customerId, productId, quantity, deliveryDate, timeSlot);
    }

    private HttpResponse<String> request(String method, String path, String body)
            throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(
                URI.create(server.applicationUrl() + path.substring(1)));
        if (body == null) builder.method(method, HttpRequest.BodyPublishers.noBody());
        else builder.header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(body));
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static JsonObject jsonObject(HttpResponse<String> response) {
        return JsonParser.parseString(response.body()).getAsJsonObject();
    }

    private static JsonArray jsonArray(HttpResponse<String> response) {
        return JsonParser.parseString(response.body()).getAsJsonArray();
    }
}
