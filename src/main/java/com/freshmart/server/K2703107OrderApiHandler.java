package com.freshmart.server;

import com.freshmart.config.K2703107DatabaseConfig;
import com.freshmart.model.K2703107Customer;
import com.freshmart.model.K2703107Order;
import com.freshmart.model.K2703107OrderBuilder;
import com.freshmart.model.K2703107OrderItem;
import com.freshmart.model.K2703107OrderStatus;
import com.freshmart.model.K2703107Product;
import com.freshmart.observer.K2703107ObserverDispatchException;
import com.freshmart.repository.K2703107CustomerRepository;
import com.freshmart.repository.K2703107OrderRepository;
import com.freshmart.repository.K2703107ProductRepository;
import com.freshmart.service.K2703107OrderLifecycleService;
import com.freshmart.service.K2703107OrderPlacementService;
import com.freshmart.service.K2703107ProductCatalogue;
import com.freshmart.strategy.K2703107PricingBreakdown;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** HTTP API for order placement, history, details, status changes, and cancellation. */
public final class K2703107OrderApiHandler implements HttpHandler {
    private static final String COLLECTION_PATH = "/api/orders";
    private static final int MAX_REQUEST_BYTES = 32 * 1024;

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        try {
            String path = exchange.getRequestURI().getPath();
            if (COLLECTION_PATH.equals(path) || (COLLECTION_PATH + "/").equals(path)) {
                handleCollection(exchange);
                return;
            }
            if ((COLLECTION_PATH + "/quote").equals(path)) {
                if (!"POST".equals(exchange.getRequestMethod())) {
                    exchange.getResponseHeaders().set("Allow", "POST");
                    sendError(exchange, 405, "Only POST is supported for an order quote.");
                    return;
                }
                K2703107Order order = buildOrder(readJsonObject(exchange));
                try (K2703107OrderPlacementService service =
                             new K2703107OrderPlacementService()) {
                    K2703107PricingBreakdown pricing = service.quoteOrder(order);
                    sendJson(exchange, 200, pricing);
                }
                return;
            }
            if (!path.startsWith(COLLECTION_PATH + "/")) {
                sendError(exchange, 404, "Order API endpoint not found.");
                return;
            }

            String remainder = path.substring((COLLECTION_PATH + "/").length());
            if (remainder.endsWith("/invoice")) {
                long orderId = parseOrderId(remainder.substring(0,
                        remainder.length() - "/invoice".length()));
                handleOrderInvoice(exchange, orderId);
            } else if (remainder.endsWith("/status")) {
                long orderId = parseOrderId(remainder.substring(0,
                        remainder.length() - "/status".length()));
                handleStatus(exchange, orderId);
            } else if (remainder.endsWith("/cancel")) {
                long orderId = parseOrderId(remainder.substring(0,
                        remainder.length() - "/cancel".length()));
                handleCancel(exchange, orderId);
            } else {
                handleOrder(exchange, parseOrderId(remainder));
            }
        } catch (ApiException exception) {
            sendError(exchange, exception.status(), exception.getMessage());
        } catch (K2703107ObserverDispatchException exception) {
            sendError(exchange, 500,
                    "The order change was committed, but observer delivery failed: "
                            + exception.getMessage());
        } catch (SQLException exception) {
            System.err.println("Order API database operation failed: " + exception.getMessage());
            if (exception.getMessage() != null
                    && exception.getMessage().contains("SQLITE_CONSTRAINT_TRIGGER")) {
                sendError(exchange, 500, "The order transaction could not be completed.");
            } else if (exception.getErrorCode() == 19) {
                sendError(exchange, 409, "The order could not be saved because related data changed.");
            } else if (exception.getErrorCode() == 5 || exception.getErrorCode() == 6) {
                sendError(exchange, 409,
                        "Inventory is being updated by another request. Refresh stock and try again.");
            } else {
                sendError(exchange, 500, "The order request could not be completed.");
            }
        } catch (IllegalArgumentException exception) {
            int status = 400;
            if (exception.getMessage() != null) {
                if (exception.getMessage().contains("was not found")) status = 404;
                else if (exception.getMessage().contains("only their own order")) status = 403;
            }
            sendError(exchange, status, safeMessage(exception));
        } catch (IllegalStateException exception) {
            sendError(exchange, 409, safeMessage(exception));
        } catch (RuntimeException exception) {
            System.err.println("Order API request failed: " + exception.getMessage());
            sendError(exchange, 500, "The order request could not be completed.");
        }
    }

    private void handleCollection(HttpExchange exchange) throws IOException, SQLException {
        String method = exchange.getRequestMethod();
        if ("GET".equals(method)) {
            String statusFilter = parseStatusFilter(exchange.getRequestURI().getRawQuery());
            try (K2703107OrderRepository repository = new K2703107OrderRepository()) {
                List<K2703107Order> orders = repository.listAllOrders();
                if (!statusFilter.isEmpty()) {
                    K2703107OrderStatus selectedStatus = K2703107OrderStatus.valueOf(statusFilter);
                    orders = orders.stream().filter(order -> order.status() == selectedStatus).toList();
                }
                sendJson(exchange, 200, orderResponses(orders));
            }
            return;
        }
        if ("POST".equals(method)) {
            K2703107Order order = buildOrder(readJsonObject(exchange));
            long orderId;
            try (K2703107OrderPlacementService service = new K2703107OrderPlacementService()) {
                orderId = service.placeOrder(order);
            }
            try (K2703107OrderRepository repository = new K2703107OrderRepository()) {
                K2703107Order stored = repository.findById(orderId)
                        .orElseThrow(() -> new SQLException("Saved order could not be reloaded."));
                sendJson(exchange, 201, K2703107OrderApiResponse.from(stored));
            }
            return;
        }
        exchange.getResponseHeaders().set("Allow", "GET, POST");
        sendError(exchange, 405, "Only GET and POST are supported for orders.");
    }

    private void handleOrder(HttpExchange exchange, long orderId) throws IOException, SQLException {
        if (!"GET".equals(exchange.getRequestMethod())) {
            exchange.getResponseHeaders().set("Allow", "GET");
            sendError(exchange, 405, "Only GET is supported for order details.");
            return;
        }
        try (K2703107OrderRepository repository = new K2703107OrderRepository()) {
            K2703107Order order = repository.findById(orderId)
                    .orElseThrow(() -> new ApiException(404, "Order was not found."));
            sendJson(exchange, 200, K2703107OrderApiResponse.from(order));
        }
    }

    private void handleOrderInvoice(HttpExchange exchange, long orderId)
            throws IOException, SQLException {
        if (!"GET".equals(exchange.getRequestMethod())) {
            exchange.getResponseHeaders().set("Allow", "GET");
            sendError(exchange, 405, "Only GET is supported for an order invoice.");
            return;
        }
        try (com.freshmart.repository.K2703107InvoiceRepository invoices =
                     new com.freshmart.repository.K2703107InvoiceRepository()) {
            var invoice = invoices.findByOrderId(orderId)
                    .orElseThrow(() -> new ApiException(404, "Invoice was not found for this order."));
            sendJson(exchange, 200, invoice);
        }
    }

    private void handleStatus(HttpExchange exchange, long orderId)
            throws IOException, SQLException {
        if (!"PATCH".equals(exchange.getRequestMethod())) {
            exchange.getResponseHeaders().set("Allow", "PATCH");
            sendError(exchange, 405, "Only PATCH is supported for order status.");
            return;
        }
        JsonObject body = readJsonObject(exchange);
        rejectUnknownFields(body, List.of("status"));
        String statusText = requiredString(body, "status");
        K2703107OrderStatus status = parseStatus(statusText);
        K2703107Order changed;
        try (K2703107OrderLifecycleService service = new K2703107OrderLifecycleService()) {
            changed = service.transitionOrderStatus(orderId, status);
        }
        sendJson(exchange, 200, K2703107OrderApiResponse.from(changed));
    }

    private void handleCancel(HttpExchange exchange, long orderId)
            throws IOException, SQLException {
        if (!"POST".equals(exchange.getRequestMethod())) {
            exchange.getResponseHeaders().set("Allow", "POST");
            sendError(exchange, 405, "Only POST is supported for order cancellation.");
            return;
        }
        JsonObject body = readJsonObject(exchange);
        rejectUnknownFields(body, List.of("customerId"));
        long customerId = requiredPositiveLong(body, "customerId");
        K2703107Order changed;
        try (K2703107OrderLifecycleService service = new K2703107OrderLifecycleService()) {
            changed = service.cancelOrder(orderId, customerId);
        }
        sendJson(exchange, 200, K2703107OrderApiResponse.from(changed));
    }

    private static K2703107Order buildOrder(JsonObject body) throws SQLException {
        rejectUnknownFields(body, List.of(
                "customerId", "items", "deliveryDate", "deliveryTimeSlot"));
        long customerId = requiredPositiveLong(body, "customerId");
        JsonElement itemsElement = body.get("items");
        if (itemsElement == null || itemsElement.isJsonNull() || !itemsElement.isJsonArray()) {
            throw new ApiException(400, "items must be a non-empty array.");
        }
        JsonArray items = itemsElement.getAsJsonArray();
        if (items.isEmpty()) throw new ApiException(400, "At least one product is required.");
        LocalDate deliveryDate;
        try {
            deliveryDate = LocalDate.parse(requiredString(body, "deliveryDate"));
        } catch (DateTimeParseException exception) {
            throw new ApiException(400, "deliveryDate must be a valid ISO date (YYYY-MM-DD).");
        }
        String timeSlot = requiredString(body, "deliveryTimeSlot");

        try (Connection connection = K2703107DatabaseConfig.getConnection();
             K2703107CustomerRepository customers = new K2703107CustomerRepository(connection);
             K2703107ProductRepository products = new K2703107ProductRepository(connection)) {
            K2703107Customer customer = customers.findById(customerId)
                    .orElseThrow(() -> new ApiException(404, "Customer was not found."));
            K2703107ProductCatalogue catalogue = new K2703107ProductCatalogue(products);
            K2703107OrderBuilder builder = new K2703107OrderBuilder(customers, catalogue)
                    .customer(customer)
                    .deliveryDate(deliveryDate)
                    .deliveryTimeSlot(timeSlot);
            for (JsonElement element : items) {
                if (!element.isJsonObject()) {
                    throw new ApiException(400, "Each item must be a JSON object.");
                }
                JsonObject item = element.getAsJsonObject();
                rejectUnknownFields(item, List.of("productId", "quantity"));
                String productId = requiredString(item, "productId");
                int quantity = requiredInteger(item, "quantity");
                if (quantity <= 0) throw new ApiException(400, "Quantity must be positive.");
                K2703107Product product;
                try {
                    product = catalogue.requireAvailableForOrder(productId);
                } catch (IllegalArgumentException exception) {
                    throw new ApiException(404, "Product " + productId + " was not found.");
                } catch (IllegalStateException exception) {
                    throw new ApiException(409, "Product " + productId
                            + " is not currently available for ordering.");
                }
                builder.addProduct(product, quantity);
            }
            try {
                return builder.build();
            } catch (IllegalStateException exception) {
                int status = exception.getMessage() != null
                        && exception.getMessage().contains("exceeds available stock") ? 409 : 400;
                throw new ApiException(status, safeMessage(exception));
            } catch (IllegalArgumentException exception) {
                throw new ApiException(400, safeMessage(exception));
            }
        }
    }

    private static List<K2703107OrderApiResponse> orderResponses(List<K2703107Order> orders) {
        List<K2703107OrderApiResponse> result = new ArrayList<>();
        for (K2703107Order order : orders) result.add(K2703107OrderApiResponse.from(order));
        return result;
    }

    static List<K2703107OrderApiResponse> orderViews(List<K2703107Order> orders) {
        return orderResponses(orders);
    }

    private static String parseStatusFilter(String rawQuery) {
        if (rawQuery == null || rawQuery.isBlank()) return "";
        Map<String, String> parameters = new LinkedHashMap<>();
        try {
            for (String pair : rawQuery.split("&", -1)) {
                String[] parts = pair.split("=", 2);
                String key = URLDecoder.decode(parts[0], StandardCharsets.UTF_8);
                String value = parts.length == 2
                        ? URLDecoder.decode(parts[1], StandardCharsets.UTF_8) : "";
                if (parameters.putIfAbsent(key, value) != null) {
                    throw new ApiException(400, "Order query parameter was repeated.");
                }
            }
        } catch (IllegalArgumentException exception) {
            throw new ApiException(400, "Order query parameters are malformed.");
        }
        if (!List.of("status").containsAll(parameters.keySet())) {
            throw new ApiException(400, "Only the status query parameter is supported.");
        }
        String status = parameters.getOrDefault("status", "");
        if (status.isBlank()) return "";
        parseStatus(status);
        return status;
    }

    private static K2703107OrderStatus parseStatus(String value) {
        try {
            return K2703107OrderStatus.valueOf(value);
        } catch (IllegalArgumentException exception) {
            throw new ApiException(400, "Unsupported order status.");
        }
    }

    private static long parseOrderId(String value) {
        if (value == null || !value.matches("[0-9]+")) {
            throw new ApiException(400, "Order ID must be a positive whole number.");
        }
        try {
            long orderId = Long.parseLong(value);
            if (orderId <= 0) throw new NumberFormatException();
            return orderId;
        } catch (NumberFormatException exception) {
            throw new ApiException(400, "Order ID must be a positive whole number.");
        }
    }

    private static long requiredPositiveLong(JsonObject body, String name) {
        JsonElement element = body.get(name);
        if (element == null || element.isJsonNull() || !element.isJsonPrimitive()
                || !element.getAsJsonPrimitive().isNumber()) {
            throw new ApiException(400, name + " must be a positive whole number.");
        }
        try {
            long value = element.getAsBigDecimal().longValueExact();
            if (value <= 0) throw new ArithmeticException();
            return value;
        } catch (ArithmeticException exception) {
            throw new ApiException(400, name + " must be a positive whole number.");
        }
    }

    private static int requiredInteger(JsonObject body, String name) {
        JsonElement element = body.get(name);
        if (element == null || element.isJsonNull() || !element.isJsonPrimitive()
                || !element.getAsJsonPrimitive().isNumber()) {
            throw new ApiException(400, name + " must be a whole number.");
        }
        try {
            return element.getAsBigDecimal().intValueExact();
        } catch (ArithmeticException exception) {
            throw new ApiException(400, name + " must be a whole number.");
        }
    }

    private static String requiredString(JsonObject body, String name) {
        JsonElement element = body.get(name);
        if (element == null || element.isJsonNull() || !element.isJsonPrimitive()
                || !element.getAsJsonPrimitive().isString()) {
            throw new ApiException(400, name + " is required and must be a string.");
        }
        String value = element.getAsString().trim();
        if (value.isEmpty()) throw new ApiException(400, name + " is required.");
        return value;
    }

    private static JsonObject readJsonObject(HttpExchange exchange) throws IOException {
        String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
        String mediaType = contentType == null ? ""
                : contentType.split(";", 2)[0].trim().toLowerCase(java.util.Locale.ROOT);
        if (!"application/json".equals(mediaType)) {
            throw new ApiException(415, "Content-Type must be application/json.");
        }
        byte[] bytes = exchange.getRequestBody().readNBytes(MAX_REQUEST_BYTES + 1);
        if (bytes.length > MAX_REQUEST_BYTES) throw new ApiException(413, "Request body is too large.");
        if (bytes.length == 0) throw new ApiException(400, "A JSON request body is required.");
        try {
            JsonElement json = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8));
            if (!json.isJsonObject()) throw new ApiException(400, "The body must be a JSON object.");
            return json.getAsJsonObject();
        } catch (JsonParseException exception) {
            throw new ApiException(400, "The request body contains malformed JSON.");
        }
    }

    private static void rejectUnknownFields(JsonObject body, List<String> allowed) {
        for (String field : body.keySet()) {
            if (!allowed.contains(field)) throw new ApiException(400, "Unsupported order field: " + field + ".");
        }
    }

    private static String safeMessage(RuntimeException exception) {
        return exception.getMessage() == null || exception.getMessage().isBlank()
                ? "The order request is invalid." : exception.getMessage();
    }

    private static void sendJson(HttpExchange exchange, int status, Object payload)
            throws IOException {
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        byte[] body = K2703107OrderApiResponse.GSON.toJson(payload)
                .getBytes(StandardCharsets.UTF_8);
        try (exchange) {
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
        }
    }

    private static void sendError(HttpExchange exchange, int status, String message)
            throws IOException {
        sendJson(exchange, status, Map.of("error", message));
    }

    private static final class ApiException extends RuntimeException {
        private final int status;

        private ApiException(int status, String message) {
            super(message);
            this.status = status;
        }

        private int status() {
            return status;
        }
    }
}
