package com.freshmart.server;

import com.freshmart.config.K2703107DatabaseConfig;
import com.freshmart.config.K2703107DatabaseInitializer;
import com.freshmart.model.K2703107Customer;
import com.freshmart.model.K2703107OrderStatus;
import com.freshmart.model.K2703107OrderStatusChangeEvent;
import com.freshmart.repository.K2703107CustomerRepository;
import com.freshmart.repository.K2703107NotificationRepository;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ResourceLock(Resources.SYSTEM_PROPERTIES)
class K2703107CustomerApiHandlerTest {
    @TempDir
    Path temporaryDirectory;

    private String originalUserDirectory;
    private K2703107CustomerRepository repository;
    private K2703107HttpServer server;
    private HttpClient client;

    @BeforeEach
    void setUp() throws Exception {
        originalUserDirectory = System.getProperty("user.dir");
        System.setProperty("user.dir", temporaryDirectory.toString());
        K2703107DatabaseInitializer.initialize();
        repository = new K2703107CustomerRepository();

        Path frontend = temporaryDirectory.resolve("frontend");
        Files.createDirectories(frontend);
        Files.writeString(frontend.resolve("index.html"), "<main>test</main>");
        server = new K2703107HttpServer(0, frontend);
        server.start();
        client = HttpClient.newHttpClient();
    }

    @AfterEach
    void tearDown() throws Exception {
        try {
            if (server != null) server.close();
            if (repository != null) repository.close();
        } finally {
            if (originalUserDirectory == null) System.clearProperty("user.dir");
            else System.setProperty("user.dir", originalUserDirectory);
        }
    }

    @Test
    void registersCustomerAndReturnsGeneratedId() throws Exception {
        HttpResponse<String> response = request("POST", "/api/customers", customerJson(
                "200012345678", "Nimal Perera", "077 123 4567", "Colombo",
                "nimal@example.com"));

        assertEquals(201, response.statusCode());
        assertTrue(jsonObject(response).get("customerId").getAsLong() > 0);
        assertEquals("200012345678", jsonObject(response).get("nic").getAsString());
    }

    @Test
    void listsRetrievesAndSearchesCustomersAcrossAllRequiredFields() throws Exception {
        K2703107Customer customer = registerSampleCustomer();
        HttpResponse<String> list = request("GET", "/api/customers", null);
        assertEquals(200, list.statusCode());
        assertEquals(1, jsonArray(list).size());

        HttpResponse<String> found = request(
                "GET", "/api/customers/" + customer.customerId(), null);
        assertEquals(200, found.statusCode());
        assertEquals(customer.email(), jsonObject(found).get("email").getAsString());

        for (String query : new String[]{"200012", "nimal", "nimal@", "123 4567"}) {
            HttpResponse<String> search = request(
                    "GET", "/api/customers?search=" + query.replace(" ", "%20"), null);
            assertEquals(200, search.statusCode());
            assertEquals(1, jsonArray(search).size(), "query: " + query);
        }
    }

    @Test
    void returnsNotFoundForUnknownCustomer() throws Exception {
        HttpResponse<String> response = request("GET", "/api/customers/999", null);

        assertEquals(404, response.statusCode());
        assertTrue(jsonObject(response).get("error").getAsString().contains("not found"));
    }

    @Test
    void rejectsDuplicateNicAndEmailWithConflict() throws Exception {
        registerSampleCustomer();
        HttpResponse<String> duplicateNic = request("POST", "/api/customers", customerJson(
                "200012345678", "Other Person", "071 222 3344", "Kandy",
                "other@example.com"));
        HttpResponse<String> duplicateEmail = request("POST", "/api/customers", customerJson(
                "199912345678", "Other Person", "071 222 3344", "Kandy",
                "nimal@example.com"));

        assertEquals(409, duplicateNic.statusCode());
        assertEquals(409, duplicateEmail.statusCode());
        assertTrue(jsonObject(duplicateNic).has("error"));
    }

    @Test
    void rejectsMissingAndInvalidCustomerFields() throws Exception {
        HttpResponse<String> missing = request("POST", "/api/customers", """
                {"nic":"NIC-2","fullName":"","contactNumber":"letters",
                 "deliveryAddress":"Colombo","email":"bad-email"}
                """);
        HttpResponse<String> invalidPhone = request("POST", "/api/customers", customerJson(
                "NIC-3", "Valid Name", "letters", "Colombo", "valid@example.com"));
        HttpResponse<String> invalidEmail = request("POST", "/api/customers", customerJson(
                "NIC-4", "Valid Name", "0771234567", "Colombo", "invalid"));
        HttpResponse<String> malformed = request("POST", "/api/customers", "{");

        assertEquals(400, missing.statusCode());
        assertEquals(400, invalidPhone.statusCode());
        assertEquals(400, invalidEmail.statusCode());
        assertEquals(400, malformed.statusCode());
        assertTrue(jsonObject(invalidEmail).has("error"));
    }

    @Test
    void updatesCustomerAndRejectsMissingOrMismatchedIds() throws Exception {
        K2703107Customer customer = registerSampleCustomer();
        HttpResponse<String> updated = request("PUT",
                "/api/customers/" + customer.customerId(), customerJson(
                        "200012345678", "Nimal P.", "077 999 1111", "Kandy",
                        "nimal.p@example.com"));

        assertEquals(200, updated.statusCode());
        assertEquals("Nimal P.", repository.findById(customer.customerId())
                .orElseThrow().fullName());
        assertEquals(404, request("PUT", "/api/customers/999", customerJson(
                "NIC-999", "Missing", "071 123 4567", "Matara", "missing@example.com"))
                .statusCode());
        assertEquals(400, request("PUT", "/api/customers/" + customer.customerId(), """
                {"customerId":999,"nic":"NIC-1","fullName":"Mismatch",
                 "contactNumber":"0771234567","deliveryAddress":"Colombo",
                 "email":"mismatch@example.com"}
                """).statusCode());
    }

    @Test
    void deletesCustomerWithoutOrdersAndReturnsNotFoundAfterward() throws Exception {
        K2703107Customer customer = registerSampleCustomer();
        HttpResponse<String> deleted = request(
                "DELETE", "/api/customers/" + customer.customerId(), null);

        assertEquals(204, deleted.statusCode());
        assertEquals(404, request(
                "GET", "/api/customers/" + customer.customerId(), null).statusCode());
    }

    @Test
    void preventsDeletingCustomerReferencedByAnOrder() throws Exception {
        K2703107Customer customer = registerSampleCustomer();
        try (Connection connection = K2703107DatabaseConfig.getConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     INSERT INTO orders
                         (customer_id, delivery_date, delivery_time_slot, order_status)
                     VALUES (?, '2026-12-20', '09:00-12:00', 'PLACED')
                     """)) {
            statement.setLong(1, customer.customerId());
            statement.executeUpdate();
        }

        HttpResponse<String> response = request(
                "DELETE", "/api/customers/" + customer.customerId(), null);
        assertEquals(409, response.statusCode());
        assertTrue(jsonObject(response).get("error").getAsString().contains("cannot be deleted"));
        assertTrue(repository.findById(customer.customerId()).isPresent());
    }

    @Test
    void rejectsInvalidIdsAndUnsupportedQueryParameters() throws Exception {
        assertEquals(400, request("GET", "/api/customers/0", null).statusCode());
        assertEquals(400, request("GET", "/api/customers/not-a-number", null).statusCode());
        assertEquals(400, request("GET", "/api/customers?unknown=x", null).statusCode());
        assertEquals(400, request("GET", "/api/customers?search=a&search=b", null).statusCode());
    }

    @Test
    void listsOnlyCustomerNotificationsNewestFirstAndHandlesEmptyOrInvalidCustomers()
            throws Exception {
        K2703107Customer customerA = registerSampleCustomer();
        K2703107Customer customerB = repository.registerCustomer(new K2703107Customer(
                "NIC-OTHER", "Other Customer", "071 222 3344", "Kandy", "other@example.com"));
        K2703107Customer customerC = repository.registerCustomer(new K2703107Customer(
                "NIC-EMPTY", "Empty Customer", "071 333 4455", "Galle", "empty@example.com"));
        long olderOrder = createOrder(customerA.customerId());
        long newerOrder = createOrder(customerA.customerId());
        long otherOrder = createOrder(customerB.customerId());
        saveNotification(new K2703107OrderStatusChangeEvent(
                olderOrder, customerA.customerId(), null, K2703107OrderStatus.PLACED,
                Instant.parse("2026-01-01T10:00:00Z")));
        saveNotification(new K2703107OrderStatusChangeEvent(
                newerOrder, customerA.customerId(), K2703107OrderStatus.PLACED,
                K2703107OrderStatus.OUT_FOR_DELIVERY,
                Instant.parse("2026-01-02T10:00:00Z")));
        saveNotification(new K2703107OrderStatusChangeEvent(
                otherOrder, customerB.customerId(), null, K2703107OrderStatus.PLACED,
                Instant.parse("2026-01-03T10:00:00Z")));

        String endpoint = "/api/customers/" + customerA.customerId() + "/notifications";
        HttpResponse<String> response = request("GET", endpoint, null);

        assertEquals(200, response.statusCode());
        JsonArray notifications = jsonArray(response);
        assertEquals(2, notifications.size());
        assertEquals(newerOrder, notifications.get(0).getAsJsonObject()
                .get("orderId").getAsLong());
        assertEquals(customerA.customerId(), notifications.get(0).getAsJsonObject()
                .get("customerId").getAsLong());
        assertTrue(notifications.get(0).getAsJsonObject().get("message").getAsString()
                .contains("out for delivery"));
        assertTrue(notifications.get(0).getAsJsonObject().has("changedAt"));
        assertEquals(olderOrder, notifications.get(1).getAsJsonObject()
                .get("orderId").getAsLong());

        HttpResponse<String> customerBResponse = request("GET", "/api/customers/"
                + customerB.customerId() + "/notifications", null);
        assertEquals(200, customerBResponse.statusCode());
        JsonArray customerBNotifications = jsonArray(customerBResponse);
        assertEquals(1, customerBNotifications.size());
        assertEquals(otherOrder, customerBNotifications.get(0).getAsJsonObject()
                .get("orderId").getAsLong());
        assertEquals(0, jsonArray(request("GET", "/api/customers/" + customerC.customerId()
                + "/notifications", null)).size());
        assertEquals(404, request("GET", "/api/customers/999/notifications", null).statusCode());
        assertEquals(400, request("GET", "/api/customers/not-a-number/notifications", null)
                .statusCode());
        assertEquals(405, request("POST", endpoint, "{}").statusCode());
    }

    private long createOrder(long customerId) throws Exception {
        try (Connection connection = K2703107DatabaseConfig.getConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     INSERT INTO orders
                         (customer_id, delivery_date, delivery_time_slot, order_status)
                     VALUES (?, '2026-12-20', '09:00-12:00', 'PLACED')
                     """, Statement.RETURN_GENERATED_KEYS)) {
            statement.setLong(1, customerId);
            statement.executeUpdate();
            try (var keys = statement.getGeneratedKeys()) {
                assertTrue(keys.next());
                return keys.getLong(1);
            }
        }
    }

    private void saveNotification(K2703107OrderStatusChangeEvent event) throws Exception {
        try (Connection connection = K2703107DatabaseConfig.getConnection()) {
            connection.setAutoCommit(false);
            try (K2703107NotificationRepository notifications =
                         new K2703107NotificationRepository(connection)) {
                notifications.saveNotification(event);
                connection.commit();
            } catch (Exception failure) {
                connection.rollback();
                throw failure;
            }
        }
    }

    private K2703107Customer registerSampleCustomer() throws Exception {
        return repository.registerCustomer(new K2703107Customer(
                "200012345678", "Nimal Perera", "077 123 4567", "Colombo",
                "nimal@example.com"));
    }

    private HttpResponse<String> request(String method, String path, String body)
            throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri(path));
        if (body == null) {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            builder.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(body));
        }
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create(server.applicationUrl() + path.substring(1));
    }

    private static JsonArray jsonArray(HttpResponse<String> response) {
        return JsonParser.parseString(response.body()).getAsJsonArray();
    }

    private static JsonObject jsonObject(HttpResponse<String> response) {
        return JsonParser.parseString(response.body()).getAsJsonObject();
    }

    private static String customerJson(
            String nic, String name, String contact, String address, String email) {
        return """
                {"nic":"%s","fullName":"%s","contactNumber":"%s",
                 "deliveryAddress":"%s","email":"%s"}
                """.formatted(nic, name, contact, address, email);
    }
}
