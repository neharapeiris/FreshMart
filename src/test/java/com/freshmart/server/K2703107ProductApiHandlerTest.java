package com.freshmart.server;

import com.freshmart.config.K2703107DatabaseInitializer;
import com.freshmart.model.K2703107Product;
import com.freshmart.model.K2703107ProductCategory;
import com.freshmart.model.K2703107StockStatus;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ResourceLock(Resources.SYSTEM_PROPERTIES)
class K2703107ProductApiHandlerTest {
    @TempDir
    Path temporaryDirectory;

    private String originalUserDirectory;
    private K2703107ProductRepository productRepository;
    private K2703107HttpServer server;
    private HttpClient client;

    @BeforeEach
    void setUp() throws Exception {
        originalUserDirectory = System.getProperty("user.dir");
        System.setProperty("user.dir", temporaryDirectory.toString());
        K2703107DatabaseInitializer.initialize();
        productRepository = new K2703107ProductRepository();
        productRepository.addProduct(product(
                "P-CARROT", "Carrot", K2703107ProductCategory.VEGETABLES, "150.00", 20,
                K2703107StockStatus.IN_STOCK));
        productRepository.addProduct(product(
                "P-APPLE", "Apple", K2703107ProductCategory.FRUITS, "250.00", 12,
                K2703107StockStatus.LOW_STOCK));
        productRepository.addProduct(product(
                "P-MILK", "Milk", K2703107ProductCategory.DAIRY, "450.00", 0,
                K2703107StockStatus.OUT_OF_STOCK));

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
        } finally {
            if (originalUserDirectory == null) System.clearProperty("user.dir");
            else System.setProperty("user.dir", originalUserDirectory);
        }
    }

    @Test
    void listsAllProducts() throws Exception {
        HttpResponse<String> response = request("GET", "/api/products", null);

        assertEquals(200, response.statusCode());
        assertEquals(3, jsonArray(response).size());
    }

    @Test
    void filtersProductsByCategory() throws Exception {
        HttpResponse<String> response = request(
                "GET", "/api/products?category=VEGETABLES", null);
        JsonArray products = jsonArray(response);

        assertEquals(200, response.statusCode());
        assertEquals(1, products.size());
        assertEquals("P-CARROT", products.get(0).getAsJsonObject()
                .get("productId").getAsString());
    }

    @Test
    void searchesByNameOrProductId() throws Exception {
        HttpResponse<String> nameResponse = request(
                "GET", "/api/products?name=car", null);
        HttpResponse<String> idResponse = request(
                "GET", "/api/products?id=APPLE", null);
        HttpResponse<String> combinedResponse = request(
                "GET", "/api/products?search=milk", null);

        assertEquals("P-CARROT", jsonArray(nameResponse).get(0)
                .getAsJsonObject().get("productId").getAsString());
        assertEquals("P-APPLE", jsonArray(idResponse).get(0)
                .getAsJsonObject().get("productId").getAsString());
        assertEquals("P-MILK", jsonArray(combinedResponse).get(0)
                .getAsJsonObject().get("productId").getAsString());
    }

    @Test
    void getsAnExistingProduct() throws Exception {
        HttpResponse<String> response = request("GET", "/api/products/P-CARROT", null);

        assertEquals(200, response.statusCode());
        assertEquals("Carrot", jsonObject(response).get("productName").getAsString());
        assertEquals("VEGETABLES", jsonObject(response).get("category").getAsString());
    }

    @Test
    void supportsProductIdsThatMatchTheStockRouteName() throws Exception {
        productRepository.addProduct(product(
                "stock", "Stock", K2703107ProductCategory.HOUSEHOLD_ESSENTIALS,
                "25.00", 1, K2703107StockStatus.IN_STOCK));

        HttpResponse<String> response = request("GET", "/api/products/stock", null);

        assertEquals(200, response.statusCode());
        assertEquals("stock", jsonObject(response).get("productId").getAsString());
    }

    @Test
    void returnsNotFoundForMissingProduct() throws Exception {
        HttpResponse<String> response = request("GET", "/api/products/MISSING", null);

        assertEquals(404, response.statusCode());
        assertTrue(jsonObject(response).get("error").getAsString().contains("not found"));
    }

    @Test
    void createsAValidProduct() throws Exception {
        HttpResponse<String> response = request("POST", "/api/products", """
                {"productId":"P-PEAR","productName":"Pear","category":"FRUITS",
                 "unitPrice":325.50,"stockQuantity":8,"stockStatus":"IN_STOCK"}
                """);

        assertEquals(201, response.statusCode());
        assertEquals("P-PEAR", jsonObject(response).get("productId").getAsString());
        assertTrue(productRepository.findById("P-PEAR").isPresent());
    }

    @Test
    void rejectsDuplicateProductIdsAndUnsupportedFields() throws Exception {
        HttpResponse<String> duplicate = request("POST", "/api/products", """
                {"productId":"P-CARROT","productName":"Carrot copy","category":"VEGETABLES",
                 "unitPrice":100,"stockQuantity":1,"stockStatus":"IN_STOCK"}
                """);
        HttpResponse<String> unsupportedField = request("POST", "/api/products", """
                {"productId":"P-EXTRA","productName":"Extra","category":"FRUITS",
                 "unitPrice":100,"stockQuantity":1,"stockStatus":"IN_STOCK","extra":"ignored"}
                """);

        assertEquals(409, duplicate.statusCode());
        assertEquals(400, unsupportedField.statusCode());
    }

    @Test
    void rejectsInvalidProductFieldsAndStockCombinations() throws Exception {
        HttpResponse<String> invalidPrice = request("POST", "/api/products", """
                {"productId":"P-BAD","productName":"Bad","category":"FRUITS",
                 "unitPrice":0,"stockQuantity":1,"stockStatus":"IN_STOCK"}
                """);
        HttpResponse<String> invalidStock = request("POST", "/api/products", """
                {"productId":"P-BAD","productName":"Bad","category":"FRUITS",
                 "unitPrice":1,"stockQuantity":0,"stockStatus":"IN_STOCK"}
                """);
        HttpResponse<String> invalidCategory = request("POST", "/api/products", """
                {"productId":"P-BAD","productName":"Bad","category":"PANTRY",
                 "unitPrice":1,"stockQuantity":1,"stockStatus":"IN_STOCK"}
                """);
        HttpResponse<String> excessivePricePrecision = request("POST", "/api/products", """
                {"productId":"P-PRECISION","productName":"Precision","category":"VEGETABLES",
                 "unitPrice":2000.005,"stockQuantity":1,"stockStatus":"IN_STOCK"}
                """);
        HttpResponse<String> invalidPriceFormat = request("POST", "/api/products", """
                {"productId":"P-PRICE-FORMAT","productName":"Price format","category":"VEGETABLES",
                 "unitPrice":"not-a-price","stockQuantity":1,"stockStatus":"IN_STOCK"}
                """);

        assertEquals(400, invalidPrice.statusCode());
        assertEquals(400, invalidStock.statusCode());
        assertEquals(400, invalidCategory.statusCode());
        assertEquals(400, excessivePricePrecision.statusCode());
        assertEquals(400, invalidPriceFormat.statusCode());
        assertTrue(jsonObject(excessivePricePrecision).get("error").getAsString()
                .contains("two decimal places"));
        assertTrue(jsonObject(invalidStock).has("error"));
    }

    @Test
    void updatesAnExistingProduct() throws Exception {
        HttpResponse<String> response = request("PUT", "/api/products/P-CARROT", """
                {"productName":"Baby Carrot","category":"VEGETABLES",
                 "unitPrice":175.25,"stockQuantity":16,"stockStatus":"LOW_STOCK"}
                """);

        assertEquals(200, response.statusCode());
        assertEquals("Baby Carrot", productRepository.findById("P-CARROT")
                .orElseThrow().productName());
        assertEquals(400, request("PUT", "/api/products/P-CARROT", """
                {"productId":"P-OTHER","productName":"Wrong ID","category":"VEGETABLES",
                 "unitPrice":100,"stockQuantity":1,"stockStatus":"IN_STOCK"}
                """).statusCode());
        assertEquals(404, request("PUT", "/api/products/UNKNOWN", """
                {"productName":"Pear","category":"FRUITS","unitPrice":20,
                 "stockQuantity":1,"stockStatus":"IN_STOCK"}
                """).statusCode());
    }

    @Test
    void deletesAnExistingProduct() throws Exception {
        HttpResponse<String> response = request("DELETE", "/api/products/P-CARROT", null);

        assertEquals(204, response.statusCode());
        assertTrue(productRepository.findById("P-CARROT").isEmpty());
        assertEquals(404, request("DELETE", "/api/products/P-CARROT", null).statusCode());
    }

    @Test
    void updatesStockAndRejectsInconsistentQuantities() throws Exception {
        HttpResponse<String> response = request("PATCH", "/api/products/P-CARROT/stock", """
                {"stockQuantity":7,"stockStatus":"LOW_STOCK"}
                """);
        HttpResponse<String> zeroStock = request("PATCH", "/api/products/P-CARROT/stock", """
                {"stockQuantity":0,"stockStatus":"OUT_OF_STOCK"}
                """);
        HttpResponse<String> inconsistent = request("PATCH", "/api/products/P-CARROT/stock", """
                {"stockQuantity":3,"stockStatus":"OUT_OF_STOCK"}
                """);

        assertEquals(200, response.statusCode());
        assertEquals(7, jsonObject(response).get("stockQuantity").getAsInt());
        assertEquals(200, zeroStock.statusCode());
        assertEquals("OUT_OF_STOCK", productRepository.findById("P-CARROT")
                .orElseThrow().stockStatus().name());
        assertEquals(400, inconsistent.statusCode());
    }

    @Test
    void handlesMalformedJsonAndUnsupportedMediaType() throws Exception {
        HttpResponse<String> malformed = request("POST", "/api/products", "{");
        HttpRequest wrongTypeRequest = HttpRequest.newBuilder(uri("/api/products"))
                .header("Content-Type", "text/plain")
                .POST(HttpRequest.BodyPublishers.ofString("{}"))
                .build();
        HttpResponse<String> wrongType = client.send(
                wrongTypeRequest, HttpResponse.BodyHandlers.ofString());

        assertEquals(400, malformed.statusCode());
        assertEquals(415, wrongType.statusCode());
        assertTrue(jsonObject(malformed).has("error"));
    }

    @Test
    void rejectsInvalidQueryParametersAndProductIds() throws Exception {
        HttpResponse<String> badCategory = request(
                "GET", "/api/products?category=UNKNOWN", null);
        HttpResponse<String> unknownParameter = request(
                "GET", "/api/products?limit=10", null);
        HttpResponse<String> ambiguousSearch = request(
                "GET", "/api/products?name=car&id=milk", null);
        HttpResponse<String> invalidId = request("GET", "/api/products/../x", null);

        assertEquals(400, badCategory.statusCode());
        assertEquals(400, unknownParameter.statusCode());
        assertEquals(400, ambiguousSearch.statusCode());
        assertTrue(invalidId.statusCode() == 400 || invalidId.statusCode() == 404);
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

    private static K2703107Product product(
            String id, String name, K2703107ProductCategory category, String price,
            int quantity, K2703107StockStatus status) {
        return new K2703107Product(
                id, name, category, new BigDecimal(price), quantity, status);
    }
}
