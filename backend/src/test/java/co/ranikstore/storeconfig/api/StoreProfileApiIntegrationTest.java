package co.ranikstore.storeconfig.api;

import static org.assertj.core.api.Assertions.assertThat;

import co.ranikstore.persistence.PersistenceSpikeApplication;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

class StoreProfileApiIntegrationTest {

    private static final String TOKEN = "store-profile-integration-session";

    @TempDir
    Path temporaryDirectory;

    private ServletWebServerApplicationContext context;
    private HttpClient client;
    private ObjectMapper json;
    private String baseUrl;
    private Path databasePath;
    private Path mediaDirectory;

    @BeforeEach
    void startHttpApplication() {
        databasePath = temporaryDirectory.resolve("store-profile.db");
        mediaDirectory = temporaryDirectory.resolve("store-media");
        startApplication();
    }

    @AfterEach
    void stopHttpApplication() {
        if (context != null) context.close();
    }

    @Test
    void profileIsSessionProtectedValidatesPersistsAndStoresLogoOutsideTheDatabase() throws Exception {
        assertThat(context.getBean(Flyway.class).info().applied())
                .extracting(info -> info.getVersion().getVersion())
                .containsExactly("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12");
        assertUnauthorized(request("GET", "/api/store-profile", null, null));
        assertUnauthorized(request("PUT", "/api/store-profile", "{}", null));
        assertUnauthorized(requestBytes("PUT", "/api/store-profile/logo", new byte[0], "image/png", null));
        assertUnauthorized(requestBytes("GET", "/api/store-profile/logo", null, null, null));

        JsonNode initial = json.readTree(request("GET", "/api/store-profile", null, TOKEN).body());
        assertThat(initial.get("commercialName").asText()).isEqualTo("Ranik Store");
        assertThat(initial.get("currencyCode").asText()).isEqualTo("COP");
        assertThat(initial.get("timezone").asText()).isEqualTo("America/Bogota");
        assertThat(initial.get("dateFormat").asText()).isEqualTo("DD/MM/YYYY");
        assertThat(initial.get("hasLogo").asBoolean()).isFalse();
        assertThat(initial.has("logoRelativePath")).isFalse();

        String update = """
                {"commercialName":"Café Ranik","phone":"+57 601 555 1234",
                 "whatsapp":"+57 300 123 4567","address":"Calle 10 # 5-20",
                 "city":"Bogotá","department":"Cundinamarca",
                 "receiptDetails":"Gracias por tu compra","dateFormat":"YYYY-MM-DD"}
                """;
        JsonNode updated = json.readTree(request("PUT", "/api/store-profile", update, TOKEN).body());
        assertThat(updated.get("commercialName").asText()).isEqualTo("Café Ranik");
        assertThat(updated.get("phone").asText()).isEqualTo("+57 601 555 1234");
        assertThat(updated.get("whatsapp").asText()).isEqualTo("+57 300 123 4567");
        assertThat(updated.get("address").asText()).isEqualTo("Calle 10 # 5-20");
        assertThat(updated.get("city").asText()).isEqualTo("Bogotá");
        assertThat(updated.get("department").asText()).isEqualTo("Cundinamarca");
        assertThat(updated.get("receiptDetails").asText()).isEqualTo("Gracias por tu compra");
        assertThat(updated.get("dateFormat").asText()).isEqualTo("YYYY-MM-DD");

        HttpResponse<String> invalid = request(
                "PUT",
                "/api/store-profile",
                """
                {"commercialName":" ","phone":null,"whatsapp":null,"address":null,
                 "city":null,"department":null,"receiptDetails":null,"dateFormat":"DD-MM-YYYY"}
                """,
                TOKEN);
        assertThat(invalid.statusCode()).isEqualTo(400);
        assertThat(invalid.body()).contains("VALIDATION_FAILED");

        byte[] png = tinyPng();
        HttpResponse<byte[]> badImage = requestBytes(
                "PUT", "/api/store-profile/logo", "not an image".getBytes(), "image/png", TOKEN);
        assertThat(badImage.statusCode()).isEqualTo(400);

        HttpResponse<byte[]> uploaded = requestBytes("PUT", "/api/store-profile/logo", png, "image/png", TOKEN);
        assertThat(uploaded.statusCode()).isEqualTo(200);
        JsonNode profileWithLogo = json.readTree(uploaded.body());
        assertThat(profileWithLogo.get("hasLogo").asBoolean()).isTrue();
        assertThat(storedLogoCount()).isEqualTo(1);

        HttpResponse<byte[]> loadedLogo = requestBytes("GET", "/api/store-profile/logo", null, null, TOKEN);
        assertThat(loadedLogo.statusCode()).isEqualTo(200);
        assertThat(loadedLogo.headers().firstValue("Content-Type").orElseThrow()).isEqualTo("image/png");
        assertThat(loadedLogo.body()).containsExactly(png);

        requestBytes("PUT", "/api/store-profile/logo", png, "image/png", TOKEN);
        assertThat(storedLogoCount()).isEqualTo(1);

        context.close();
        context = null;
        startApplication();
        JsonNode afterRestart = json.readTree(request("GET", "/api/store-profile", null, TOKEN).body());
        assertThat(afterRestart.get("commercialName").asText()).isEqualTo("Café Ranik");
        assertThat(afterRestart.get("dateFormat").asText()).isEqualTo("YYYY-MM-DD");
        assertThat(afterRestart.get("hasLogo").asBoolean()).isTrue();
        assertThat(requestBytes("GET", "/api/store-profile/logo", null, null, TOKEN).body())
                .containsExactly(png);
    }

    private void startApplication() {
        context = (ServletWebServerApplicationContext) new SpringApplicationBuilder(PersistenceSpikeApplication.class)
                .web(WebApplicationType.SERVLET)
                .properties(
                        "spring.datasource.url=jdbc:sqlite:" + databasePath,
                        "spring.datasource.driver-class-name=org.sqlite.JDBC",
                        "spring.datasource.username=",
                        "spring.datasource.password=",
                        "spring.jpa.hibernate.ddl-auto=validate",
                        "spring.datasource.hikari.maximum-pool-size=1",
                        "server.address=127.0.0.1",
                        "server.port=0",
                        "ranik.desktop.session-token=" + TOKEN,
                        "ranik.store-profile.media-directory=" + mediaDirectory,
                        "spring.main.banner-mode=off")
                .run();
        client = HttpClient.newHttpClient();
        json = context.getBean(ObjectMapper.class);
        baseUrl = "http://127.0.0.1:" + context.getWebServer().getPort();
    }

    private byte[] tinyPng() throws Exception {
        BufferedImage image = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        return output.toByteArray();
    }

    private long storedLogoCount() throws Exception {
        try (Stream<Path> files = Files.list(mediaDirectory)) {
            return files.count();
        }
    }

    private HttpResponse<String> request(String method, String path, String body, String token) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .header("Content-Type", "application/json");
        if (token != null) request.header("X-Ranik-Session", token);
        if (body == null) request.method(method, HttpRequest.BodyPublishers.noBody());
        else request.method(method, HttpRequest.BodyPublishers.ofString(body));
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<byte[]> requestBytes(
            String method, String path, byte[] body, String contentType, String token) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(baseUrl + path));
        if (contentType != null) request.header("Content-Type", contentType);
        if (token != null) request.header("X-Ranik-Session", token);
        if (body == null) request.method(method, HttpRequest.BodyPublishers.noBody());
        else request.method(method, HttpRequest.BodyPublishers.ofByteArray(body));
        return client.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private void assertUnauthorized(HttpResponse<?> response) throws Exception {
        assertThat(response.statusCode()).isEqualTo(401);
        String body = response.body() instanceof byte[] bytes
                ? new String(bytes, java.nio.charset.StandardCharsets.UTF_8)
                : response.body().toString();
        JsonNode error = json.readTree(body);
        assertThat(error.get("code").asText()).isEqualTo("UNAUTHORIZED");
        assertThat(body).doesNotContain(TOKEN, "stackTrace", "SQLException");
    }
}
