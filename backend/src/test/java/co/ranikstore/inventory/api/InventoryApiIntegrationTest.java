package co.ranikstore.inventory.api;

import static org.assertj.core.api.Assertions.assertThat;

import co.ranikstore.catalog.service.CategoryService;
import co.ranikstore.catalog.service.ProductBaseService;
import co.ranikstore.catalog.service.ProductVariantService;
import co.ranikstore.persistence.PersistenceSpikeApplication;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

class InventoryApiIntegrationTest {

    private static final String TOKEN = "inventory-api-integration-session";

    @TempDir
    Path temporaryDirectory;

    private ServletWebServerApplicationContext context;
    private HttpClient client;
    private ObjectMapper json;
    private String baseUrl;
    private String variantId;

    @BeforeEach
    void startHttpApplication() {
        context = (ServletWebServerApplicationContext) new SpringApplicationBuilder(PersistenceSpikeApplication.class)
                .web(WebApplicationType.SERVLET)
                .properties(
                        "spring.datasource.url=jdbc:sqlite:" + temporaryDirectory.resolve("inventory-api.db"),
                        "spring.datasource.driver-class-name=org.sqlite.JDBC",
                        "spring.datasource.username=",
                        "spring.datasource.password=",
                        "spring.jpa.hibernate.ddl-auto=validate",
                        "spring.datasource.hikari.maximum-pool-size=1",
                        "server.address=127.0.0.1",
                        "server.port=0",
                        "ranik.desktop.session-token=" + TOKEN,
                        "spring.main.banner-mode=off")
                .run();
        client = HttpClient.newHttpClient();
        json = context.getBean(ObjectMapper.class);
        baseUrl = "http://127.0.0.1:" + context.getWebServer().getPort();

        String suffix = java.util.UUID.randomUUID().toString().substring(0, 8);
        var category = context.getBean(CategoryService.class)
                .create(new CategoryService.CategoryData("Inventario API " + suffix, null));
        var product = context.getBean(ProductBaseService.class).create(category.getId(),
                new ProductBaseService.ProductBaseData(
                        "Café API " + suffix, null, "Colombia", null, null, null, null, null));
        variantId = context.getBean(ProductVariantService.class).create(
                product.getId(),
                new ProductVariantService.ProductVariantData("API-" + suffix, 250, "GROUND", 25000L, 2))
                .getId();
    }

    @AfterEach
    void stopHttpApplication() {
        if (context != null) context.close();
    }

    @Test
    void inventoryEndpointsValidateSessionPersistMovementsAndKeepBalanceAtomic() throws Exception {
        assertThat(context.getBean(Flyway.class).info().applied())
                .extracting(info -> info.getVersion().getVersion())
                .containsExactly("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12");

        assertUnauthorized(request("GET", "/api/inventory", null, null));
        assertUnauthorized(request("POST", movementPath(), movement("RECEIPT", 10), null));

        JsonNode inventoryPage = json.readTree(request("GET", "/api/inventory?page=0&size=10", null, TOKEN).body());
        assertThat(inventoryPage.get("totalElements").asLong()).isEqualTo(1);
        assertThat(inventoryPage.get("content").get(0).get("variantId").asText()).isEqualTo(variantId);
        assertThat(inventoryPage.get("content").get(0).get("quantityOnHand").asInt()).isZero();
        assertThat(inventoryPage.get("content").get(0).get("quantityReserved").asLong()).isZero();
        assertThat(inventoryPage.get("content").get(0).get("quantityAvailable").asLong()).isZero();
        assertThat(inventoryPage.get("content").get(0).get("variantActive").asBoolean()).isTrue();
        JsonNode skuSearch = json.readTree(request("GET", "/api/inventory?search=API-", null, TOKEN).body());
        assertThat(skuSearch.get("totalElements").asLong()).isEqualTo(1);
        JsonNode productSearch = json.readTree(request("GET", "/api/inventory?search=Caf%C3%A9+API", null, TOKEN).body());
        assertThat(productSearch.get("totalElements").asLong()).isEqualTo(1);

        JsonNode inventory = json.readTree(
                request("GET", "/api/inventory/variants/" + variantId, null, TOKEN).body());
        assertThat(inventory.get("quantityOnHand").asInt()).isZero();
        assertThat(inventory.get("quantityReserved").asLong()).isZero();
        assertThat(inventory.get("quantityAvailable").asLong()).isZero();
        assertThat(request("GET", movementPath(), null, TOKEN).statusCode()).isEqualTo(200);
        assertThat(json.readTree(request("GET", movementPath(), null, TOKEN).body()).get("content")).isEmpty();

        assertMovement("RECEIPT", 10, 10);
        assertMovement("ADJUSTMENT_IN", 2, 12);
        assertMovement("ADJUSTMENT_OUT", 3, 9);
        assertMovement("DAMAGE_OUT", 1, 8);
        JsonNode stockedInventory = json.readTree(
                request("GET", "/api/inventory/variants/" + variantId, null, TOKEN).body());
        assertThat(stockedInventory.get("quantityOnHand").asInt()).isEqualTo(8);
        assertThat(stockedInventory.get("quantityReserved").asLong()).isZero();
        assertThat(stockedInventory.get("quantityAvailable").asLong()).isEqualTo(8);

        HttpResponse<String> invalidQuantity = request("POST", movementPath(), movement("RECEIPT", 0), TOKEN);
        assertThat(invalidQuantity.statusCode()).isEqualTo(400);

        HttpResponse<String> negativeBalance = request(
                "POST", movementPath(), movement("ADJUSTMENT_OUT", 9), TOKEN);
        assertThat(negativeBalance.statusCode()).isEqualTo(409);
        assertThat(json.readTree(negativeBalance.body()).get("code").asText()).isEqualTo("INSUFFICIENT_INVENTORY");

        JsonNode pagedMovements = json.readTree(
                request("GET", movementPath() + "?page=0&size=2", null, TOKEN).body());
        assertThat(pagedMovements.get("totalElements").asLong()).isEqualTo(4);
        assertThat(pagedMovements.get("totalPages").asInt()).isEqualTo(2);
        assertThat(pagedMovements.get("content")).hasSize(2);

        JdbcTemplate jdbc = context.getBean(JdbcTemplate.class);
        jdbc.execute("""
                CREATE TRIGGER test_fail_inventory_movement_insert
                BEFORE INSERT ON inventory_movement
                BEGIN SELECT RAISE(ABORT, 'fallo de prueba'); END
                """);
        try {
            HttpResponse<String> failedMovement = request("POST", movementPath(), movement("RECEIPT", 5), TOKEN);
            assertThat(failedMovement.statusCode()).isEqualTo(500);
        } finally {
            jdbc.execute("DROP TRIGGER test_fail_inventory_movement_insert");
        }

        JsonNode unchangedInventory = json.readTree(
                request("GET", "/api/inventory/variants/" + variantId, null, TOKEN).body());
        assertThat(unchangedInventory.get("quantityOnHand").asInt()).isEqualTo(8);
        JsonNode unchangedMovements = json.readTree(request("GET", movementPath(), null, TOKEN).body());
        assertThat(unchangedMovements.get("totalElements").asLong()).isEqualTo(4);

        assertThat(request("GET", "/api/inventory/variants/not-a-uuid", null, TOKEN).statusCode()).isEqualTo(400);
        assertThat(request("GET", "/api/inventory/variants/" + java.util.UUID.randomUUID(), null, TOKEN).statusCode())
                .isEqualTo(404);
        assertThat(request("GET", "/api/inventory?sort=variant.sku", null, TOKEN).statusCode()).isEqualTo(400);
    }

    private void assertMovement(String type, int quantity, int expectedBalance) throws Exception {
        HttpResponse<String> response = request("POST", movementPath(), movement(type, quantity), TOKEN);
        assertThat(response.statusCode()).isEqualTo(201);
        JsonNode saved = json.readTree(response.body());
        assertThat(saved.get("type").asText()).isEqualTo(type);
        assertThat(saved.get("quantity").asInt()).isEqualTo(quantity);
        assertThat(saved.get("balanceAfter").asInt()).isEqualTo(expectedBalance);
    }

    private String movementPath() {
        return "/api/inventory/variants/" + variantId + "/movements";
    }

    private String movement(String type, int quantity) {
        return "{\"type\":\"" + type + "\",\"quantity\":" + quantity
                + ",\"reason\":\"Prueba API\"}";
    }

    private HttpResponse<String> request(String method, String path, String body, String token) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .header("Content-Type", "application/json");
        if (token != null) request.header("X-Ranik-Session", token);
        if (body == null) request.method(method, HttpRequest.BodyPublishers.noBody());
        else request.method(method, HttpRequest.BodyPublishers.ofString(body));
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private void assertUnauthorized(HttpResponse<String> response) throws Exception {
        assertThat(response.statusCode()).isEqualTo(401);
        JsonNode error = json.readTree(response.body());
        assertThat(error.get("code").asText()).isEqualTo("UNAUTHORIZED");
    }
}
