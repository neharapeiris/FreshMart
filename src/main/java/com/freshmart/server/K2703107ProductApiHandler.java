package com.freshmart.server;

import com.freshmart.model.K2703107Product;
import com.freshmart.model.K2703107ProductCategory;
import com.freshmart.model.K2703107StockStatus;
import com.freshmart.repository.K2703107ProductRepository;
import com.freshmart.service.K2703107ProductCatalogue;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonParseException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** HTTP API for product catalogue and administrator product operations. */
public final class K2703107ProductApiHandler implements HttpHandler {
    private static final String COLLECTION_PATH = "/api/products";
    private static final int MAX_REQUEST_BYTES = 16 * 1024;
    private static final Gson GSON = new Gson();

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        String operation = "read";
        try {
            String path = exchange.getRequestURI().getPath();
            if (COLLECTION_PATH.equals(path) || (COLLECTION_PATH + "/").equals(path)) {
                operation = "collection";
                handleCollection(exchange);
                return;
            }
            if (!path.startsWith(COLLECTION_PATH + "/")) {
                sendError(exchange, 404, "Product API endpoint not found.");
                return;
            }

            String remainder = path.substring((COLLECTION_PATH + "/").length());
            if (remainder.endsWith("/stock")) {
                String stockProductId = remainder.substring(
                        0, remainder.length() - "/stock".length());
                if (stockProductId.isBlank() || stockProductId.contains("/")
                        || ".".equals(stockProductId) || "..".equals(stockProductId)) {
                    throw new ApiException(400, "Product ID is invalid.");
                }
                operation = "stock";
                handleStock(exchange, stockProductId.trim());
                return;
            }

            if (remainder.isBlank() || remainder.contains("/")) {
                throw new ApiException(400, "Product ID is invalid.");
            }
            String productId = remainder.trim();
            if (productId.isEmpty() || ".".equals(productId) || "..".equals(productId)) {
                throw new ApiException(400, "Product ID is invalid.");
            }

            operation = "DELETE".equals(exchange.getRequestMethod()) ? "delete" : "product";
            handleProduct(exchange, productId);
        } catch (ApiException exception) {
            sendError(exchange, exception.status(), exception.getMessage());
        } catch (SQLException exception) {
            System.err.println("Product API database operation failed: " + exception.getMessage());
            if (exception.getErrorCode() == 19) {
                String conflict = "delete".equals(operation)
                        ? "This product cannot be removed because it is referenced by existing records."
                        : "A product with this ID already exists.";
                sendError(exchange, 409, conflict);
            } else {
                sendError(exchange, 500, "The product request could not be completed.");
            }
        } catch (RuntimeException exception) {
            System.err.println("Product API request failed: " + exception.getMessage());
            sendError(exchange, 500, "The product request could not be completed.");
        }
    }

    private void handleCollection(HttpExchange exchange) throws IOException, SQLException {
        String method = exchange.getRequestMethod();
        if ("GET".equals(method)) {
            Map<String, String> parameters = parseQuery(exchange.getRequestURI().getRawQuery());
            rejectUnknownParameters(parameters, List.of("category", "search", "name", "id"));
            Optional<K2703107ProductCategory> category = parseOptionalEnum(
                    parameters.get("category"), K2703107ProductCategory.class, "category");

            List<String> searchTerms = new ArrayList<>();
            for (String key : List.of("search", "name", "id")) {
                String term = parameters.get(key);
                if (term != null && !term.isBlank()) searchTerms.add(key);
            }
            if (searchTerms.size() > 1) {
                throw new ApiException(400,
                        "Use only one of the search, name, or id query parameters.");
            }

            try (K2703107ProductRepository repository = new K2703107ProductRepository()) {
                K2703107ProductCatalogue catalogue = new K2703107ProductCatalogue(repository);
                List<K2703107Product> products;
                if (searchTerms.isEmpty()) {
                    products = category.isPresent()
                            ? catalogue.browseByCategory(category.get())
                            : catalogue.browseAllProducts();
                } else {
                    String key = searchTerms.get(0);
                    String term = parameters.get(key).trim();
                    products = switch (key) {
                        case "name" -> catalogue.searchByName(term);
                        case "id" -> catalogue.searchByProductId(term);
                        default -> catalogue.search(term);
                    };
                    if (category.isPresent()) {
                        K2703107ProductCategory selectedCategory = category.get();
                        products = products.stream()
                                .filter(product -> product.category() == selectedCategory)
                                .toList();
                    }
                }
                sendJson(exchange, 200, products);
            }
            return;
        }

        if ("POST".equals(method)) {
            JsonObject body = readJsonObject(exchange);
            rejectUnknownFields(body, List.of(
                    "productId", "productName", "category", "unitPrice",
                    "stockQuantity", "stockStatus"));
            K2703107Product product = parseProduct(body, null, true);
            try (K2703107ProductRepository repository = new K2703107ProductRepository()) {
                if (repository.findById(product.productId()).isPresent()) {
                    throw new ApiException(409, "A product with this ID already exists.");
                }
                repository.addProduct(product);
                sendJson(exchange, 201, product);
            }
            return;
        }

        exchange.getResponseHeaders().set("Allow", "GET, POST");
        sendError(exchange, 405, "Only GET and POST are supported for products.");
    }

    private void handleProduct(HttpExchange exchange, String productId)
            throws IOException, SQLException {
        String method = exchange.getRequestMethod();
        if (!("GET".equals(method) || "PUT".equals(method) || "DELETE".equals(method))) {
            exchange.getResponseHeaders().set("Allow", "GET, PUT, DELETE");
            sendError(exchange, 405, "Only GET, PUT, and DELETE are supported for a product.");
            return;
        }

        try (K2703107ProductRepository repository = new K2703107ProductRepository()) {
            if ("GET".equals(method)) {
                K2703107Product product = repository.findById(productId)
                        .orElseThrow(() -> new ApiException(404, "Product was not found."));
                sendJson(exchange, 200, product);
            } else if ("PUT".equals(method)) {
                JsonObject body = readJsonObject(exchange);
                rejectUnknownFields(body, List.of(
                        "productId", "productName", "category", "unitPrice",
                        "stockQuantity", "stockStatus"));
                K2703107Product product = parseProduct(body, productId, false);
                if (!repository.updateProduct(product)) {
                    throw new ApiException(404, "Product was not found.");
                }
                sendJson(exchange, 200, product);
            } else {
                if (!repository.removeProduct(productId)) {
                    throw new ApiException(404, "Product was not found.");
                }
                sendNoContent(exchange);
            }
        }
    }

    private void handleStock(HttpExchange exchange, String productId)
            throws IOException, SQLException {
        if (!"PATCH".equals(exchange.getRequestMethod())) {
            exchange.getResponseHeaders().set("Allow", "PATCH");
            sendError(exchange, 405, "Only PATCH is supported for product stock.");
            return;
        }

        JsonObject body = readJsonObject(exchange);
        rejectUnknownFields(body, List.of("stockQuantity", "stockStatus"));
        int quantity = requiredInteger(body, "stockQuantity");
        K2703107StockStatus status = requiredEnum(
                body, "stockStatus", K2703107StockStatus.class);
        validateStockState(quantity, status);

        try (K2703107ProductRepository repository = new K2703107ProductRepository()) {
            if (!repository.updateStock(productId, quantity, status)) {
                throw new ApiException(404, "Product was not found.");
            }
            K2703107Product product = repository.findById(productId)
                    .orElseThrow(() -> new ApiException(404, "Product was not found."));
            sendJson(exchange, 200, product);
        }
    }

    private static K2703107Product parseProduct(
            JsonObject body, String pathProductId, boolean requireBodyId) {
        String productId = pathProductId;
        if (requireBodyId) {
            productId = requiredString(body, "productId");
        } else if (body.has("productId")) {
            String suppliedId = requiredString(body, "productId");
            if (!pathProductId.equals(suppliedId)) {
                throw new ApiException(400, "Product ID in the body must match the URL.");
            }
        }

        String name = requiredString(body, "productName");
        K2703107ProductCategory category = requiredEnum(
                body, "category", K2703107ProductCategory.class);
        BigDecimal unitPrice = requiredDecimal(body, "unitPrice");
        int stockQuantity = requiredInteger(body, "stockQuantity");
        K2703107StockStatus stockStatus = requiredEnum(
                body, "stockStatus", K2703107StockStatus.class);
        validateStockState(stockQuantity, stockStatus);

        try {
            return new K2703107Product(
                    productId, name, category, unitPrice, stockQuantity, stockStatus);
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw new ApiException(400, exception.getMessage());
        }
    }

    private static JsonObject readJsonObject(HttpExchange exchange) throws IOException {
        String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
        String mediaType = contentType == null
                ? "" : contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        if (!"application/json".equals(mediaType)) {
            throw new ApiException(415, "Content-Type must be application/json.");
        }

        byte[] bytes = exchange.getRequestBody().readNBytes(MAX_REQUEST_BYTES + 1);
        if (bytes.length > MAX_REQUEST_BYTES) {
            throw new ApiException(413, "Request body is too large.");
        }
        if (bytes.length == 0) {
            throw new ApiException(400, "A JSON request body is required.");
        }

        try {
            JsonElement json = JsonParser.parseString(
                    new String(bytes, StandardCharsets.UTF_8));
            if (!json.isJsonObject()) {
                throw new ApiException(400, "The request body must be a JSON object.");
            }
            return json.getAsJsonObject();
        } catch (JsonParseException exception) {
            throw new ApiException(400, "The request body contains malformed JSON.");
        }
    }

    private static String requiredString(JsonObject body, String name) {
        JsonElement value = requiredValue(body, name);
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
            throw new ApiException(400, name + " must be a string.");
        }
        String text = value.getAsString().trim();
        if (text.isEmpty()) throw new ApiException(400, name + " is required.");
        return text;
    }

    private static BigDecimal requiredDecimal(JsonObject body, String name) {
        JsonElement value = requiredValue(body, name);
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
            throw new ApiException(400, name + " must be a number.");
        }
        try {
            return value.getAsBigDecimal();
        } catch (NumberFormatException exception) {
            throw new ApiException(400, name + " must be a valid decimal number.");
        }
    }

    private static int requiredInteger(JsonObject body, String name) {
        BigDecimal value = requiredDecimal(body, name);
        try {
            return value.intValueExact();
        } catch (ArithmeticException exception) {
            throw new ApiException(400, name + " must be a whole number in range.");
        }
    }

    private static <E extends Enum<E>> E requiredEnum(
            JsonObject body, String name, Class<E> enumType) {
        String value = requiredString(body, name);
        try {
            return Enum.valueOf(enumType, value);
        } catch (IllegalArgumentException exception) {
            throw new ApiException(400, name + " has an unsupported value.");
        }
    }

    private static <E extends Enum<E>> Optional<E> parseOptionalEnum(
            String value, Class<E> enumType, String label) {
        if (value == null || value.isBlank()) return Optional.empty();
        try {
            return Optional.of(Enum.valueOf(enumType, value.trim()));
        } catch (IllegalArgumentException exception) {
            throw new ApiException(400, "Unsupported " + label + " value.");
        }
    }

    private static JsonElement requiredValue(JsonObject body, String name) {
        JsonElement value = body.get(name);
        if (value == null || value.isJsonNull()) {
            throw new ApiException(400, name + " is required.");
        }
        return value;
    }

    private static void validateStockState(int quantity, K2703107StockStatus status) {
        if (quantity < 0) {
            throw new ApiException(400, "stockQuantity cannot be negative.");
        }
        if (quantity == 0 && status != K2703107StockStatus.OUT_OF_STOCK) {
            throw new ApiException(400,
                    "A zero quantity must use OUT_OF_STOCK status.");
        }
        if (quantity > 0 && status == K2703107StockStatus.OUT_OF_STOCK) {
            throw new ApiException(400,
                    "OUT_OF_STOCK status requires a zero quantity.");
        }
    }

    private static Map<String, String> parseQuery(String rawQuery) {
        Map<String, String> parameters = new LinkedHashMap<>();
        if (rawQuery == null || rawQuery.isBlank()) return parameters;
        try {
            for (String pair : rawQuery.split("&")) {
                String[] parts = pair.split("=", 2);
                String key = URLDecoder.decode(parts[0], StandardCharsets.UTF_8);
                String value = parts.length == 2
                        ? URLDecoder.decode(parts[1], StandardCharsets.UTF_8) : "";
                if (parameters.putIfAbsent(key, value) != null) {
                    throw new ApiException(400, "A query parameter was supplied more than once.");
                }
            }
        } catch (IllegalArgumentException exception) {
            throw new ApiException(400, "Query parameters are malformed.");
        }
        return parameters;
    }

    private static void rejectUnknownParameters(
            Map<String, String> parameters, List<String> allowed) {
        for (String key : parameters.keySet()) {
            if (!allowed.contains(key)) {
                throw new ApiException(400, "Unsupported query parameter: " + key + ".");
            }
        }
    }

    private static void rejectUnknownFields(JsonObject body, List<String> allowed) {
        for (String field : body.keySet()) {
            if (!allowed.contains(field)) {
                throw new ApiException(400, "Unsupported product field: " + field + ".");
            }
        }
    }

    private static void sendJson(HttpExchange exchange, int status, Object payload)
            throws IOException {
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        byte[] body = GSON.toJson(payload).getBytes(StandardCharsets.UTF_8);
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
            super(message == null || message.isBlank()
                    ? "The request is invalid." : message);
            this.status = status;
        }

        private int status() {
            return status;
        }
    }
}
