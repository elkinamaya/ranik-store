package co.ranikstore.catalog.api;

import static org.assertj.core.api.Assertions.assertThat;

import co.ranikstore.persistence.PersistenceSpikeApplication;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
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

class CatalogApiIntegrationTest {

    private static final String TOKEN = "api-integration-test-session-secret";
    @TempDir Path temporaryDirectory;
    private ServletWebServerApplicationContext context;
    private HttpClient client;
    private ObjectMapper json;
    private String baseUrl;

    @BeforeEach
    void startHttpApplication() {
        context = (ServletWebServerApplicationContext) new SpringApplicationBuilder(PersistenceSpikeApplication.class)
                .web(WebApplicationType.SERVLET)
                .properties(
                        "spring.datasource.url=jdbc:sqlite:" + temporaryDirectory.resolve("catalog-api.db"),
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
    }

    @AfterEach
    void stopHttpApplication() {
        if (context != null) context.close();
    }

    @Test
    void catalogHttpApiValidatesPersistsFiltersAndProtectsAllRoutes() throws Exception {
        assertThat(context.getBean(Flyway.class).info().applied())
                .extracting(info -> info.getVersion().getVersion())
                .containsExactly("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12");

        assertUnauthorized(requestWithToken("/api/catalog/categories", null), null);
        String wrongToken = "incorrect-session-token-for-test";
        assertUnauthorized(requestWithToken("/api/catalog/categories", wrongToken), wrongToken);
        HttpResponse<String> authorizedCategories = requestWithToken("/api/catalog/categories", TOKEN);
        assertThat(authorizedCategories.statusCode()).isEqualTo(200);
        assertThat(json.readTree(authorizedCategories.body()).isArray()).isTrue();

        HttpResponse<String> categoryCreated = request("POST", "/api/catalog/categories",
                "{\"name\":\"Café Especial\",\"description\":\"Origen\",\"id\":\"forged\"}", true);
        assertThat(categoryCreated.statusCode()).isEqualTo(201);
        JsonNode category = json.readTree(categoryCreated.body());
        String categoryId = category.get("id").asText();
        assertThat(categoryId).hasSize(36);
        assertThat(category.get("name").asText()).isEqualTo("Café Especial");
        assertThat(category.has("createdAt")).isTrue();
        assertThat(request("GET", "/api/catalog/categories/" + categoryId, null, true).statusCode()).isEqualTo(200);
        assertThat(request("PUT", "/api/catalog/categories/" + categoryId,
                "{\"name\":\"Café Selección\",\"description\":null}", true).statusCode()).isEqualTo(200);
        assertError(request("POST", "/api/catalog/categories", "{\"name\":\"café   selección\"}", true),
                409, "RESOURCE_CONFLICT");
        assertError(request("POST", "/api/catalog/categories", "{\"name\":\" \"}", true),
                400, "VALIDATION_FAILED");
        assertError(request("GET", "/api/catalog/categories/not-a-uuid", null, true), 404, "RESOURCE_NOT_FOUND");

        String productRequest = "{\"categoryId\":\"" + categoryId
                + "\",\"name\":\"Sierra Verde\",\"origin\":\"Colombia\",\"region\":\"Huila\"}";
        HttpResponse<String> productCreated = request("POST", "/api/catalog/products", productRequest, true);
        assertThat(productCreated.statusCode()).isEqualTo(201);
        String productId = json.readTree(productCreated.body()).get("id").asText();
        assertThat(request("GET", "/api/catalog/products/" + productId, null, true).statusCode()).isEqualTo(200);
        assertThat(request("PUT", "/api/catalog/products/" + productId,
                productRequest.replace("Sierra Verde", "Sierra Verde Reserva"), true).statusCode()).isEqualTo(200);
        request("POST", "/api/catalog/products", productRequest.replace("Sierra Verde", "Montaña Azul"), true);
        JsonNode products = json.readTree(request("GET", "/api/catalog/products?name=sierr&categoryId="
                + categoryId + "&active=true&page=0&size=1&sort=name&direction=asc", null, true).body());
        assertThat(products.get("content")).hasSize(1);
        assertThat(products.get("totalElements").asLong()).isEqualTo(1);
        JsonNode secondPage = json.readTree(request("GET", "/api/catalog/products?page=0&size=1", null, true).body());
        assertThat(secondPage.get("totalElements").asLong()).isEqualTo(2);
        assertError(request("GET", "/api/catalog/products?sort=category.name", null, true), 400, "INVALID_REQUEST");
        assertError(request("GET", "/api/catalog/products?size=101", null, true), 400, "INVALID_REQUEST");

        String variantRequest = "{\"sku\":\"CAF-250\",\"presentationGrams\":250,"
                + "\"grindMode\":\"WHOLE_BEAN\",\"priceCop\":28000,\"minimumStock\":3}";
        HttpResponse<String> variantCreated = request("POST", "/api/catalog/products/" + productId + "/variants",
                variantRequest, true);
        assertThat(variantCreated.statusCode()).isEqualTo(201);
        String variantId = json.readTree(variantCreated.body()).get("id").asText();
        assertThat(request("GET", "/api/catalog/variants/" + variantId, null, true).statusCode()).isEqualTo(200);
        assertThat(request("GET", "/api/catalog/variants/by-sku/caf-250", null, true).statusCode()).isEqualTo(200);
        assertError(request("POST", "/api/catalog/products/" + productId + "/variants", variantRequest, true),
                409, "RESOURCE_CONFLICT");
        assertError(request("POST", "/api/catalog/products/" + productId + "/variants",
                variantRequest.replace("28000", "-1"), true), 400, "VALIDATION_FAILED");
        assertThat(request("PUT", "/api/catalog/variants/" + variantId,
                variantRequest.replace("CAF-250", "CAF-500").replace("250", "500"), true).statusCode()).isEqualTo(200);
        JsonNode variants = json.readTree(request("GET", "/api/catalog/products/" + productId
                + "/variants?sku=CAF&active=true&page=0&size=10&sort=sku&direction=desc", null, true).body());
        assertThat(variants.get("totalElements").asLong()).isEqualTo(1);

        assertUnauthorized(requestWithToken("/api/catalog/products", null), null);
        assertUnauthorized(requestWithToken("/api/catalog/variants/" + variantId, null), null);
        assertThat(request("DELETE", "/api/catalog/products/" + productId, null, true).statusCode()).isEqualTo(405);
    }

    private HttpResponse<String> requestWithToken(String path, String token) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(baseUrl + path));
        if (token != null) request.header("X-Ranik-Session", token);
        return client.send(request.GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private void assertUnauthorized(HttpResponse<String> response, String suppliedToken) throws Exception {
        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.headers().firstValue("Content-Type").orElse("")).startsWith("application/json");
        JsonNode error = json.readTree(response.body());
        assertThat(error.get("code").asText()).isEqualTo("UNAUTHORIZED");
        assertThat(error.get("message").asText()).isNotBlank();
        assertThat(error.get("details").isObject()).isTrue();
        assertThat(error.hasNonNull("timestamp")).isTrue();
        assertThat(response.body()).doesNotContain(TOKEN, "incorrect-session-token-for-test", "stackTrace", "SQLException");
        if (suppliedToken != null) assertThat(response.body()).doesNotContain(suppliedToken);
    }

    private HttpResponse<String> request(String method, String path, String body, boolean authenticated) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .header("Content-Type", "application/json");
        if (authenticated) request.header("X-Ranik-Session", TOKEN);
        if (body == null) request.method(method, HttpRequest.BodyPublishers.noBody());
        else request.method(method, HttpRequest.BodyPublishers.ofString(body));
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private void assertError(HttpResponse<String> response, int status, String code) throws Exception {
        assertThat(response.statusCode()).isEqualTo(status);
        JsonNode error = json.readTree(response.body());
        assertThat(error.get("code").asText()).isEqualTo(code);
        assertThat(error.hasNonNull("message")).isTrue();
        assertThat(error.has("details")).isTrue();
        assertThat(error.has("timestamp")).isTrue();
        assertThat(response.body()).doesNotContain("SQLException", "SELECT ", "stackTrace", "C:\\");
    }
}
