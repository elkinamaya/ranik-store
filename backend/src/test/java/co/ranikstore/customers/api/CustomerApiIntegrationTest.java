package co.ranikstore.customers.api;

import static org.assertj.core.api.Assertions.assertThat;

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

class CustomerApiIntegrationTest {

    private static final String TOKEN = "customer-api-integration-session";

    @TempDir
    Path temporaryDirectory;

    private ServletWebServerApplicationContext context;
    private HttpClient client;
    private ObjectMapper json;
    private String baseUrl;

    @BeforeEach
    void startHttpApplication() {
        context = (ServletWebServerApplicationContext) new SpringApplicationBuilder(PersistenceSpikeApplication.class)
                .web(WebApplicationType.SERVLET)
                .properties(
                        "spring.datasource.url=jdbc:sqlite:" + temporaryDirectory.resolve("customer-api.db"),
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
    void customerApiValidatesPersistsSearchesPaginatesAndProtectsSoftStatus() throws Exception {
        assertThat(context.getBean(Flyway.class).info().applied())
                .extracting(info -> info.getVersion().getVersion())
                .containsExactly("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12");
        assertUnauthorized(request("GET", "/api/customers", null, null));
        assertUnauthorized(request("POST", "/api/customers", customerBody("Sin sesión", "+57 300 123 4567"), null));

        JsonNode first = createCustomer("Ana Pérez", "+57 (300) 123-4567");
        String firstId = first.get("id").asText();
        assertThat(firstId).hasSize(36);
        assertThat(first.get("phoneDisplay").asText()).isEqualTo("+57 (300) 123-4567");
        assertThat(first.has("phoneNormalized")).isFalse();
        assertThat(first.get("active").asBoolean()).isTrue();
        assertUnauthorized(request("GET", "/api/customers/" + firstId, null, null));

        JsonNode second = createCustomer("Bruno Gómez", "+57 300 123 4567");
        assertThat(second.get("id").asText()).isNotEqualTo(firstId);

        JsonNode byName = json.readTree(request(
                "GET", "/api/customers?search=ana%20p%C3%A9rez&page=0&size=10", null, TOKEN).body());
        assertThat(byName.get("totalElements").asLong()).isEqualTo(1);
        assertThat(byName.get("content").get(0).get("id").asText()).isEqualTo(firstId);

        JsonNode byPhone = json.readTree(request(
                "GET", "/api/customers?search=300-123-4567&page=0&size=10", null, TOKEN).body());
        assertThat(byPhone.get("totalElements").asLong()).isEqualTo(2);
        JsonNode firstPage = json.readTree(request("GET", "/api/customers?page=0&size=1", null, TOKEN).body());
        assertThat(firstPage.get("content")).hasSize(1);
        assertThat(firstPage.get("totalElements").asLong()).isEqualTo(2);
        assertThat(firstPage.get("totalPages").asInt()).isEqualTo(2);
        assertThat(json.readTree(request("GET", "/api/customers?active=false", null, TOKEN).body())
                .get("totalElements").asLong()).isZero();

        String update = """
                {"name":"Ana María Pérez","phone":"+57 301 111 2233",
                 "email":"ana@example.com","notes":"Prefiere contacto\\npor WhatsApp",
                 "address":"Carrera 1 # 2-3","city":"Medellín","neighborhood":"El Poblado"}
                """;
        JsonNode updated = json.readTree(request("PUT", "/api/customers/" + firstId, update, TOKEN).body());
        assertThat(updated.get("name").asText()).isEqualTo("Ana María Pérez");
        assertThat(updated.get("phoneDisplay").asText()).isEqualTo("+57 301 111 2233");
        assertThat(updated.get("email").asText()).isEqualTo("ana@example.com");
        assertThat(updated.get("notes").asText()).isEqualTo("Prefiere contacto\npor WhatsApp");
        assertThat(updated.get("address").asText()).isEqualTo("Carrera 1 # 2-3");
        assertThat(updated.get("city").asText()).isEqualTo("Medellín");
        assertThat(updated.get("neighborhood").asText()).isEqualTo("El Poblado");
        JdbcTemplate jdbc = context.getBean(JdbcTemplate.class);
        assertThat(jdbc.queryForObject(
                "SELECT phone_normalized FROM customer WHERE id = ?", String.class, firstId))
                .isEqualTo("+573011112233");
        assertThat(json.readTree(request("GET", "/api/customers/" + firstId, null, TOKEN).body())
                .get("name").asText()).isEqualTo("Ana María Pérez");
        assertThat(json.readTree(request("GET", "/api/customers?search=3001234567", null, TOKEN).body())
                .get("totalElements").asLong()).isEqualTo(1);

        JsonNode inactive = json.readTree(request(
                "PATCH", "/api/customers/" + firstId + "/status", "{\"active\":false}", TOKEN).body());
        assertThat(inactive.get("active").asBoolean()).isFalse();
        assertThat(json.readTree(request("GET", "/api/customers?active=false", null, TOKEN).body())
                .get("totalElements").asLong()).isEqualTo(1);
        JsonNode active = json.readTree(request(
                "PATCH", "/api/customers/" + firstId + "/status", "{\"active\":true}", TOKEN).body());
        assertThat(active.get("active").asBoolean()).isTrue();

        assertError(request("POST", "/api/customers", customerBody(" ", "+57 300 123 4567"), TOKEN),
                400, "VALIDATION_FAILED");
        assertError(request("POST", "/api/customers", customerBody("Teléfono inválido", "12-3"), TOKEN),
                400, "VALIDATION_FAILED");
        assertError(request("POST", "/api/customers",
                "{\"name\":\"Correo inválido\",\"phone\":\"+57 300 123 4567\",\"email\":\"no-es-correo\"}", TOKEN),
                400, "VALIDATION_FAILED");
        assertError(request("GET", "/api/customers?size=101", null, TOKEN), 400, "INVALID_REQUEST");
        assertError(request("GET", "/api/customers/not-a-uuid", null, TOKEN), 400, "INVALID_REQUEST");
        assertError(request("GET", "/api/customers/00000000-0000-0000-0000-000000000000", null, TOKEN),
                404, "RESOURCE_NOT_FOUND");
        assertThat(request("DELETE", "/api/customers/" + firstId, null, TOKEN).statusCode()).isEqualTo(405);
        assertThat(jdbc.queryForList("PRAGMA foreign_key_check")).isEmpty();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM customer WHERE id = ?", Integer.class, firstId)).isEqualTo(1);
    }

    private JsonNode createCustomer(String name, String phone) throws Exception {
        HttpResponse<String> response = request("POST", "/api/customers", customerBody(name, phone), TOKEN);
        assertThat(response.statusCode()).isEqualTo(201);
        return json.readTree(response.body());
    }

    private String customerBody(String name, String phone) {
        return "{\"name\":\"" + name + "\",\"phone\":\"" + phone
                + "\",\"email\":null,\"notes\":null,"
                + "\"address\":null,\"city\":null,\"neighborhood\":null}";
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
        assertThat(json.readTree(response.body()).get("code").asText()).isEqualTo("UNAUTHORIZED");
        assertThat(response.body()).doesNotContain(TOKEN, "stackTrace", "SQLException");
    }

    private void assertError(HttpResponse<String> response, int status, String code) throws Exception {
        assertThat(response.statusCode()).isEqualTo(status);
        JsonNode error = json.readTree(response.body());
        assertThat(error.get("code").asText()).isEqualTo(code);
        assertThat(error.hasNonNull("message")).isTrue();
        assertThat(error.has("details")).isTrue();
        assertThat(error.hasNonNull("timestamp")).isTrue();
        assertThat(response.body()).doesNotContain("SQLException", "stackTrace");
    }
}
