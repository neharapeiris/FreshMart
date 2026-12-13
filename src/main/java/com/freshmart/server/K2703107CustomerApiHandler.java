package com.freshmart.server;

import com.freshmart.model.K2703107Customer;
import com.freshmart.model.K2703107CustomerNotification;
import com.freshmart.repository.K2703107CustomerRepository;
import com.freshmart.repository.K2703107InvoiceRepository;
import com.freshmart.repository.K2703107NotificationRepository;
import com.freshmart.repository.K2703107OrderRepository;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** HTTP API for customer registration and account maintenance. */
public final class K2703107CustomerApiHandler implements HttpHandler {
    private static final String COLLECTION_PATH = "/api/customers";
    private static final int MAX_REQUEST_BYTES = 16 * 1024;
    private static final Gson GSON = new Gson();

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        try {
            String path = exchange.getRequestURI().getPath();
            if (COLLECTION_PATH.equals(path) || (COLLECTION_PATH + "/").equals(path)) {
                handleCollection(exchange);
                return;
            }
            if (!path.startsWith(COLLECTION_PATH + "/")) {
                sendError(exchange, 404, "Customer API endpoint not found.");
                return;
            }

            String rawId = path.substring((COLLECTION_PATH + "/").length());
            if (rawId.endsWith("/orders")) {
                long customerId = parseCustomerId(
                        rawId.substring(0, rawId.length() - "/orders".length()));
                handleCustomerOrders(exchange, customerId);
                return;
            }
            if (rawId.endsWith("/invoices")) {
                long customerId = parseCustomerId(
                        rawId.substring(0, rawId.length() - "/invoices".length()));
                handleCustomerInvoices(exchange, customerId);
                return;
            }
            if (rawId.endsWith("/notifications")) {
                long customerId = parseCustomerId(
                        rawId.substring(0, rawId.length() - "/notifications".length()));
                handleCustomerNotifications(exchange, customerId);
                return;
            }
            long customerId = parseCustomerId(rawId);
            handleCustomer(exchange, customerId);
        } catch (ApiException exception) {
            sendError(exchange, exception.status(), exception.getMessage());
        } catch (SQLException exception) {
            System.err.println("Customer API database operation failed: " + exception.getMessage());
            if (exception.getErrorCode() == 19) {
                String method = exchange.getRequestMethod();
                if ("DELETE".equals(method)) {
                    sendError(exchange, 409,
                            "This customer cannot be deleted because existing records refer to them.");
                } else {
                    sendError(exchange, 409,
                            "The NIC or email address is already registered.");
                }
            } else {
                sendError(exchange, 500, "The customer request could not be completed.");
            }
        } catch (RuntimeException exception) {
            System.err.println("Customer API request failed: " + exception.getMessage());
            sendError(exchange, 500, "The customer request could not be completed.");
        }
    }

    private void handleCustomerOrders(HttpExchange exchange, long customerId)
            throws IOException, SQLException {
        if (!"GET".equals(exchange.getRequestMethod())) {
            exchange.getResponseHeaders().set("Allow", "GET");
            sendError(exchange, 405, "Only GET is supported for customer order history.");
            return;
        }
        try (K2703107CustomerRepository customers = new K2703107CustomerRepository();
             K2703107OrderRepository orders = new K2703107OrderRepository()) {
            if (customers.findById(customerId).isEmpty()) {
                throw new ApiException(404, "Customer was not found.");
            }
            sendOrdersJson(exchange, 200,
                    K2703107OrderApiHandler.orderViews(orders.listOrdersByCustomerId(customerId)));
        }
    }

    private void handleCustomerInvoices(HttpExchange exchange, long customerId)
            throws IOException, SQLException {
        if (!"GET".equals(exchange.getRequestMethod())) {
            exchange.getResponseHeaders().set("Allow", "GET");
            sendError(exchange, 405, "Only GET is supported for customer invoice history.");
            return;
        }
        try (K2703107CustomerRepository customers = new K2703107CustomerRepository();
             K2703107InvoiceRepository invoices = new K2703107InvoiceRepository()) {
            if (customers.findById(customerId).isEmpty()) {
                throw new ApiException(404, "Customer was not found.");
            }
            sendInvoicesJson(exchange, 200, invoices.listByCustomerId(customerId));
        }
    }

    private void handleCustomerNotifications(HttpExchange exchange, long customerId)
            throws IOException, SQLException {
        if (!"GET".equals(exchange.getRequestMethod())) {
            exchange.getResponseHeaders().set("Allow", "GET");
            sendError(exchange, 405, "Only GET is supported for customer notifications.");
            return;
        }
        try (K2703107CustomerRepository customers = new K2703107CustomerRepository();
             K2703107NotificationRepository notifications = new K2703107NotificationRepository()) {
            if (customers.findById(customerId).isEmpty()) {
                throw new ApiException(404, "Customer was not found.");
            }
            JsonArray response = new JsonArray();
            for (K2703107CustomerNotification notification
                    : notifications.findByCustomerId(customerId)) {
                JsonObject item = new JsonObject();
                item.addProperty("notificationId", notification.notificationId());
                item.addProperty("orderId", notification.orderId());
                item.addProperty("customerId", notification.customerId());
                item.add("previousStatus", notification.previousStatus() == null
                        ? JsonNull.INSTANCE
                        : new com.google.gson.JsonPrimitive(notification.previousStatus().name()));
                item.addProperty("newStatus", notification.newStatus().name());
                item.addProperty("changedAt", notification.changedAt().toString());
                item.addProperty("message", notification.message());
                response.add(item);
            }
            sendJson(exchange, 200, response);
        }
    }

    private void handleCollection(HttpExchange exchange) throws IOException, SQLException {
        String method = exchange.getRequestMethod();
        if ("GET".equals(method)) {
            Optional<String> search = parseSearch(exchange.getRequestURI().getRawQuery());
            try (K2703107CustomerRepository repository = new K2703107CustomerRepository()) {
                sendJson(exchange, 200, search.isPresent()
                        ? repository.search(search.get()) : repository.listCustomers());
            }
            return;
        }
        if ("POST".equals(method)) {
            JsonObject body = readJsonObject(exchange);
            if (body.has("customerId")) {
                throw new ApiException(400, "customerId is assigned by the server.");
            }
            K2703107Customer customer = parseCustomer(body, 0);
            try (K2703107CustomerRepository repository = new K2703107CustomerRepository()) {
                K2703107Customer registered = repository.registerCustomer(customer);
                sendJson(exchange, 201, registered);
            }
            return;
        }
        exchange.getResponseHeaders().set("Allow", "GET, POST");
        sendError(exchange, 405, "Only GET and POST are supported for customers.");
    }

    private void handleCustomer(HttpExchange exchange, long customerId)
            throws IOException, SQLException {
        String method = exchange.getRequestMethod();
        if (!("GET".equals(method) || "PUT".equals(method) || "DELETE".equals(method))) {
            exchange.getResponseHeaders().set("Allow", "GET, PUT, DELETE");
            sendError(exchange, 405, "Only GET, PUT, and DELETE are supported for a customer.");
            return;
        }

        try (K2703107CustomerRepository repository = new K2703107CustomerRepository()) {
            if ("GET".equals(method)) {
                K2703107Customer customer = repository.findById(customerId)
                        .orElseThrow(() -> new ApiException(404, "Customer was not found."));
                sendJson(exchange, 200, customer);
            } else if ("PUT".equals(method)) {
                K2703107Customer customer = parseCustomer(readJsonObject(exchange), customerId);
                if (!repository.updateCustomer(customer)) {
                    throw new ApiException(404, "Customer was not found.");
                }
                sendJson(exchange, 200, customer);
            } else if (!repository.removeCustomer(customerId)) {
                throw new ApiException(404, "Customer was not found.");
            } else {
                sendNoContent(exchange);
            }
        }
    }

    private static Optional<String> parseSearch(String rawQuery) {
        if (rawQuery == null || rawQuery.isBlank()) return Optional.empty();
        String[] pairs = rawQuery.split("&", -1);
        if (pairs.length != 1) {
            throw new ApiException(400, "Only one search query parameter is supported.");
        }
        String[] parts = pairs[0].split("=", 2);
        String key = decode(parts[0]);
        if (!"search".equals(key)) {
            throw new ApiException(400, "Unsupported customer query parameter: " + key + ".");
        }
        String value = parts.length == 2 ? decode(parts[1]).trim() : "";
        return value.isEmpty() ? Optional.empty() : Optional.of(value);
    }

    private static String decode(String value) {
        try {
            return java.net.URLDecoder.decode(value, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException exception) {
            throw new ApiException(400, "Customer query parameters are malformed.");
        }
    }

    private static long parseCustomerId(String value) {
        if (value == null || !value.matches("[0-9]+")) {
            throw new ApiException(400, "Customer ID must be a positive whole number.");
        }
        try {
            long customerId = Long.parseLong(value);
            if (customerId <= 0) throw new NumberFormatException();
            return customerId;
        } catch (NumberFormatException exception) {
            throw new ApiException(400, "Customer ID must be a positive whole number.");
        }
    }

    private static K2703107Customer parseCustomer(JsonObject body, long customerId) {
        rejectUnknownFields(body, List.of(
                "customerId", "nic", "fullName", "contactNumber", "deliveryAddress", "email"));
        if (body.has("customerId")) {
            JsonElement value = body.get("customerId");
            if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
                throw new ApiException(400, "customerId must be a number.");
            }
            try {
                if (value.getAsBigDecimal().longValueExact() != customerId) {
                    throw new ApiException(400, "Customer ID in the body must match the URL.");
                }
            } catch (ArithmeticException exception) {
                throw new ApiException(400, "customerId must be a whole number.");
            }
        }

        try {
            return new K2703107Customer(customerId,
                    requiredString(body, "nic"),
                    requiredString(body, "fullName"),
                    requiredString(body, "contactNumber"),
                    requiredString(body, "deliveryAddress"),
                    requiredString(body, "email"));
        } catch (IllegalArgumentException exception) {
            throw new ApiException(400, exception.getMessage());
        }
    }

    private static JsonObject readJsonObject(HttpExchange exchange) throws IOException {
        String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
        String mediaType = contentType == null ? ""
                : contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        if (!"application/json".equals(mediaType)) {
            throw new ApiException(415, "Content-Type must be application/json.");
        }
        byte[] bytes = exchange.getRequestBody().readNBytes(MAX_REQUEST_BYTES + 1);
        if (bytes.length > MAX_REQUEST_BYTES) {
            throw new ApiException(413, "Request body is too large.");
        }
        if (bytes.length == 0) throw new ApiException(400, "A JSON request body is required.");
        try {
            JsonElement json = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8));
            if (!json.isJsonObject()) {
                throw new ApiException(400, "The request body must be a JSON object.");
            }
            return json.getAsJsonObject();
        } catch (JsonParseException exception) {
            throw new ApiException(400, "The request body contains malformed JSON.");
        }
    }

    private static String requiredString(JsonObject body, String name) {
        JsonElement value = body.get(name);
        if (value == null || value.isJsonNull()
                || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
            throw new ApiException(400, name + " is required and must be a string.");
        }
        String text = value.getAsString().trim();
        if (text.isEmpty()) throw new ApiException(400, name + " is required.");
        return text;
    }

    private static void rejectUnknownFields(JsonObject body, List<String> allowed) {
        for (String field : body.keySet()) {
            if (!allowed.contains(field)) {
                throw new ApiException(400, "Unsupported customer field: " + field + ".");
            }
        }
    }

    private static void sendJson(HttpExchange exchange, int status, Object payload)
            throws IOException {
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        byte[] body = GSON.toJson(payload).getBytes(StandardCharsets.UTF_8);
        sendBytes(exchange, status, body);
    }

    private static void sendOrdersJson(HttpExchange exchange, int status, Object payload)
            throws IOException {
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        byte[] body = K2703107OrderApiResponse.GSON.toJson(payload)
                .getBytes(StandardCharsets.UTF_8);
        sendBytes(exchange, status, body);
    }

    private static void sendInvoicesJson(HttpExchange exchange, int status, Object payload)
            throws IOException {
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        byte[] body = K2703107InvoiceApiHandler.json().toJson(payload)
                .getBytes(StandardCharsets.UTF_8);
        sendBytes(exchange, status, body);
    }

    private static void sendBytes(HttpExchange exchange, int status, byte[] body)
            throws IOException {
        try (exchange) {
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
        }
    }

    private static void sendNoContent(HttpExchange exchange) throws IOException {
        try (exchange) {
            exchange.sendResponseHeaders(204, -1);
        }
    }

    private static void sendError(HttpExchange exchange, int status, String message)
            throws IOException {
        sendJson(exchange, status, Map.of("error", message));
    }

    private static final class ApiException extends RuntimeException {
        private final int status;

        private ApiException(int status, String message) {
            super(message == null || message.isBlank() ? "The request is invalid." : message);
            this.status = status;
        }

        private int status() {
            return status;
        }
    }
}
