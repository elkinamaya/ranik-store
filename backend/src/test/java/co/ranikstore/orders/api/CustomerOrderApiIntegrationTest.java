package co.ranikstore.orders.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import co.ranikstore.catalog.persistence.ProductBase;
import co.ranikstore.catalog.persistence.ProductCategory;
import co.ranikstore.catalog.persistence.ProductVariant;
import co.ranikstore.catalog.service.CategoryService;
import co.ranikstore.catalog.service.CategoryService.CategoryData;
import co.ranikstore.catalog.service.ProductBaseService;
import co.ranikstore.catalog.service.ProductBaseService.ProductBaseData;
import co.ranikstore.catalog.service.ProductVariantService;
import co.ranikstore.catalog.service.ProductVariantService.ProductVariantData;
import co.ranikstore.customers.persistence.Customer;
import co.ranikstore.customers.persistence.CustomerRepository;
import co.ranikstore.inventory.persistence.InventoryMovementType;
import co.ranikstore.inventory.persistence.InventoryMovementRepository;
import co.ranikstore.inventory.persistence.InventoryReservationRepository;
import co.ranikstore.inventory.service.InventoryService;
import co.ranikstore.orders.domain.ReservationStatus;
import co.ranikstore.persistence.PersistenceSpikeApplication;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteException;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

class CustomerOrderApiIntegrationTest {

    private static final String TOKEN = "orders-integration-test-session-secret";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Bogota");

    @TempDir
    Path temporaryDirectory;

    private ServletWebServerApplicationContext context;
    private HttpClient client;
    private ObjectMapper json;
    private String baseUrl;
    private String variantId;
    private String productId;
    private Customer customer;

    @BeforeEach
    void startHttpApplication() {
        context = (ServletWebServerApplicationContext) new SpringApplicationBuilder(PersistenceSpikeApplication.class)
                .web(WebApplicationType.SERVLET)
                .properties(
                        "spring.datasource.url=jdbc:sqlite:" + temporaryDirectory.resolve("orders-api.db"),
                        "spring.datasource.driver-class-name=org.sqlite.JDBC",
                        "spring.datasource.username=",
                        "spring.datasource.password=",
                        "spring.jpa.hibernate.ddl-auto=validate",
                        "spring.datasource.hikari.maximum-pool-size=5",
                        "server.address=127.0.0.1",
                        "server.port=0",
                        "ranik.desktop.session-token=" + TOKEN,
                        "spring.main.banner-mode=off")
                .run();
        client = HttpClient.newHttpClient();
        json = context.getBean(ObjectMapper.class);
        baseUrl = "http://127.0.0.1:" + context.getWebServer().getPort();

        String suffix = UUID.randomUUID().toString().substring(0, 8);
        VariantFixture fixture = createVariant(suffix);
        variantId = fixture.variantId();
        productId = fixture.productId();
        CustomerRepository customers = context.getBean(CustomerRepository.class);
        customer = customers.saveAndFlush(new Customer(
                "Cliente pedido " + suffix, "573001234567", "+57 300 123 4567", null, null));
        context.getBean(InventoryService.class).recordMovement(
                variantId, InventoryMovementType.RECEIPT,
                5, "Existencia inicial de prueba", null, null, null);
    }

    @AfterEach
    void stopHttpApplication() {
        if (context != null) context.close();
    }

    @Test
    void createsConfirmsDispatchesAndDeliversRegisteredCustomerOrder() throws Exception {
        assertThat(context.getBean(Flyway.class).info().applied())
                .extracting(info -> info.getVersion().getVersion())
                .containsExactly("1", "2", "3", "4", "5", "6", "7", "8", "9");
        assertUnauthorized(request("GET", "/api/orders", null, false));
        assertUnauthorized(request("POST", "/api/orders", "{}", false));

        HttpResponse<String> created = request("POST", "/api/orders", homeOrderBody(customer.getId(), 2), true);
        assertThat(created.statusCode()).isEqualTo(201);
        JsonNode order = json.readTree(created.body());
        String orderId = order.get("id").asText();
        assertThat(order.get("status").asText()).isEqualTo("RECIBIDO");
        assertThat(order.get("buyerNameSnapshot").asText()).isEqualTo(customer.getName());
        assertThat(order.get("subtotalCop").asLong()).isEqualTo(50000);
        assertThat(order.get("totalCop").asLong()).isEqualTo(55000);
        assertThat(order.get("items").get(0).get("productNameSnapshot").asText()).startsWith("Café pedido");
        assertThat(order.get("shipment").isNull()).isTrue();

        context.getBean(ProductBaseService.class).update(
                productId, new ProductBaseData("Nombre actualizado", null, null, null, null, null, null, null));
        context.getBean(ProductVariantService.class).update(
                variantId, new ProductVariantData("ORD-ACTUALIZADO", 500, "WHOLE_BEAN", 30000L, 3));
        CustomerRepository customers = context.getBean(CustomerRepository.class);
        Customer editedCustomer = customers.findById(customer.getId()).orElseThrow();
        editedCustomer.setName("Nombre cambiado después");
        customers.saveAndFlush(editedCustomer);
        JsonNode loaded = json.readTree(request("GET", "/api/orders/" + orderId, null, true).body());
        assertThat(loaded.get("buyerNameSnapshot").asText()).isEqualTo(customer.getName());
        assertThat(loaded.get("items").get(0).get("productNameSnapshot").asText()).startsWith("Café pedido");
        assertThat(loaded.get("items").get(0).get("skuSnapshot").asText()).startsWith("ORD-");
        assertThat(loaded.get("items").get(0).get("presentationGrams").asInt()).isEqualTo(250);
        assertThat(loaded.get("items").get(0).get("unitPriceCop").asLong()).isEqualTo(25000);

        JsonNode filtered = json.readTree(request(
                "GET",
                "/api/orders?status=RECIBIDO&customerId=" + customer.getId() + "&page=0&size=1",
                null,
                true).body());
        assertThat(filtered.get("content")).hasSize(1);
        assertThat(filtered.get("totalElements").asLong()).isEqualTo(1);
        assertThat(request("GET", "/api/orders?size=101", null, true).statusCode()).isEqualTo(400);

        assertThat(request("POST", "/api/orders/" + orderId + "/confirm", null, true).statusCode()).isEqualTo(200);
        assertThat(request("PUT", "/api/orders/" + orderId, homeOrderBody(customer.getId(), 2), true).statusCode())
                .isEqualTo(409);
        JsonNode confirmed = json.readTree(request("GET", "/api/orders/" + orderId, null, true).body());
        assertThat(confirmed.get("status").asText()).isEqualTo("CONFIRMADO");
        String shipmentId = confirmed.get("shipment").get("id").asText();
        InventoryService inventory = context.getBean(InventoryService.class);
        assertThat(inventory.availability(variantId).physical()).isEqualTo(5);
        assertThat(inventory.availability(variantId).reserved()).isEqualTo(2);

        assertThat(request("POST", "/api/orders/" + orderId + "/preparation", null, true).statusCode()).isEqualTo(200);
        assertThat(request("POST", "/api/orders/" + orderId + "/ready-for-shipment", null, true).statusCode())
                .isEqualTo(200);
        JdbcTemplate jdbc = context.getBean(JdbcTemplate.class);
        jdbc.execute("""
                CREATE TRIGGER test_fail_sale_movement
                BEFORE INSERT ON inventory_movement
                WHEN NEW.type = 'SALE_OUT'
                BEGIN SELECT RAISE(ABORT, 'fallo de prueba'); END
                """);
        HttpResponse<String> rejectedDispatch = request(
                "POST", "/api/shipments/" + shipmentId + "/dispatch", "{}", true);
        assertThat(rejectedDispatch.statusCode()).isEqualTo(500);
        jdbc.execute("DROP TRIGGER test_fail_sale_movement");
        JsonNode readyAfterRollback = json.readTree(request("GET", "/api/orders/" + orderId, null, true).body());
        assertThat(readyAfterRollback.get("status").asText()).isEqualTo("LISTO_PARA_ENVIO");
        assertThat(readyAfterRollback.get("shipment").get("status").asText()).isEqualTo("PENDING");
        assertThat(inventory.availability(variantId).physical()).isEqualTo(5);
        assertThat(inventory.availability(variantId).reserved()).isEqualTo(2);
        assertThat(context.getBean(InventoryReservationRepository.class)
                .findAllByOrderItem_Order_Id(orderId))
                .singleElement()
                .satisfies(reservation -> assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.RESERVED));

        HttpResponse<String> dispatched = request(
                "POST", "/api/shipments/" + shipmentId + "/dispatch",
                "{\"carrierName\":\"Mensajería\",\"trackingNumber\":\"GUIA-123\",\"notes\":null}", true);
        assertThat(dispatched.statusCode()).isEqualTo(200);
        assertThat(json.readTree(dispatched.body()).get("status").asText()).isEqualTo("IN_TRANSIT");
        assertThat(inventory.availability(variantId).physical()).isEqualTo(3);
        assertThat(inventory.availability(variantId).reserved()).isZero();
        assertThat(context.getBean(InventoryMovementRepository.class).findAllByVariant_IdOrderByOccurredAtDesc(variantId))
                .anySatisfy(movement -> assertThat(movement.getType().name()).isEqualTo("SALE_OUT"));
        assertThat(context.getBean(InventoryReservationRepository.class)
                .findAllByOrderItem_Order_Id(orderId))
                .singleElement()
                .satisfies(reservation -> assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.CONSUMED));
        assertThat(request("POST", "/api/shipments/" + shipmentId + "/dispatch", "{}", true).statusCode())
                .isEqualTo(409);
        assertThat(request(
                "POST", "/api/shipments/" + shipmentId + "/incident", "{\"reason\":\"Dirección incompleta\"}", true)
                .statusCode()).isEqualTo(200);
        assertThat(json.readTree(request("GET", "/api/shipments/" + shipmentId, null, true).body())
                .get("status").asText()).isEqualTo("INCIDENT");
        assertThat(request("POST", "/api/shipments/" + shipmentId + "/deliver", null, true).statusCode())
                .isEqualTo(409);
        assertThat(request("POST", "/api/shipments/" + shipmentId + "/resume", null, true).statusCode())
                .isEqualTo(200);

        assertThat(request("POST", "/api/shipments/" + shipmentId + "/deliver", null, true).statusCode())
                .isEqualTo(200);
        JsonNode delivered = json.readTree(request("GET", "/api/orders/" + orderId, null, true).body());
        assertThat(delivered.get("status").asText()).isEqualTo("ENTREGADO");
        assertThat(delivered.get("history")).hasSize(6);
        String historyId = delivered.get("history").get(0).get("id").asText();
        assertThatThrownBy(() -> jdbc.update(
                "UPDATE order_status_history SET reason = 'alterado' WHERE id = ?", historyId))
                .hasRootCauseInstanceOf(SQLiteException.class);
        assertThatThrownBy(() -> jdbc.update("DELETE FROM order_status_history WHERE id = ?", historyId))
                .hasRootCauseInstanceOf(SQLiteException.class);
        assertThat(request("POST", "/api/orders/" + orderId + "/cancel", "{\"reason\":\"No procede\"}", true)
                .statusCode()).isEqualTo(409);
    }

    @Test
    void rollsBackInsufficientReservationAndReleasesCancelledReservations() throws Exception {
        VariantFixture unavailableVariant = createVariant(UUID.randomUUID().toString().substring(0, 8));
        String insufficientBody = homeOrderBodyWithLines(null, """
                {"variantId":"%s","quantity":1},
                {"variantId":"%s","quantity":1}
                """.formatted(variantId, unavailableVariant.variantId()));
        HttpResponse<String> insufficientOrder = request("POST", "/api/orders", insufficientBody, true);
        assertThat(insufficientOrder.statusCode()).isEqualTo(201);
        String insufficientId = json.readTree(insufficientOrder.body()).get("id").asText();
        assertThat(request("POST", "/api/orders/" + insufficientId + "/confirm", null, true).statusCode())
                .isEqualTo(409);
        JsonNode unchanged = json.readTree(request("GET", "/api/orders/" + insufficientId, null, true).body());
        assertThat(unchanged.get("status").asText()).isEqualTo("RECIBIDO");
        assertThat(unchanged.get("shipment").isNull()).isTrue();
        assertThat(context.getBean(InventoryReservationRepository.class)
                .findAllByOrderItem_Order_Id(insufficientId)).isEmpty();
        assertThat(context.getBean(InventoryService.class).availability(variantId).physical()).isEqualTo(5);

        HttpResponse<String> created = request("POST", "/api/orders", homeOrderBody(null, 4), true);
        String orderId = json.readTree(created.body()).get("id").asText();
        assertThat(request("POST", "/api/orders/" + orderId + "/confirm", null, true).statusCode()).isEqualTo(200);
        assertThat(request("POST", "/api/orders/" + orderId + "/cancel", "{\"reason\":\"Cliente desistió\"}", true)
                .statusCode()).isEqualTo(200);
        JsonNode cancelled = json.readTree(request("GET", "/api/orders/" + orderId, null, true).body());
        assertThat(cancelled.get("status").asText()).isEqualTo("CANCELADO");
        assertThat(cancelled.get("shipment").get("status").asText()).isEqualTo("CANCELLED");
        var reservation = context.getBean(InventoryReservationRepository.class)
                .findAllByOrderItem_Order_Id(orderId).get(0);
        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.RELEASED);
        assertThat(context.getBean(InventoryService.class).availability(variantId).reserved()).isZero();
        assertThatThrownBy(() -> context.getBean(JdbcTemplate.class).update(
                "UPDATE inventory_reservation SET status = 'RESERVED', released_at = NULL WHERE id = ?",
                reservation.getId()))
                .hasRootCauseInstanceOf(SQLiteException.class);
    }

    @Test
    void acceptsOccasionalPickupAndRejectsInvalidOrderInput() throws Exception {
        HttpResponse<String> created = request(
                "POST",
                "/api/orders",
                """
                {
                  "customerId": null,
                  "buyerName": "  Comprador ocasional ",
                  "buyerPhone": null,
                  "channel": "PRESENCIAL",
                  "deliveryMode": "PICKUP",
                  "shippingCop": 0,
                  "recipientName": null,
                  "recipientPhone": null,
                  "deliveryAddress": null,
                  "notes": null,
                  "items": [{"variantId": "%s", "quantity": 1}]
                }
                """.formatted(variantId),
                true);
        assertThat(created.statusCode()).isEqualTo(201);
        JsonNode order = json.readTree(created.body());
        assertThat(order.get("buyerNameSnapshot").asText()).isEqualTo("Comprador ocasional");
        assertThat(order.get("deliveryMode").asText()).isEqualTo("PICKUP");
        assertThat(request("POST", "/api/orders/" + order.get("id").asText() + "/confirm", null, true).statusCode())
                .isEqualTo(200);
        String orderId = order.get("id").asText();
        assertThat(request("POST", "/api/orders/" + orderId + "/preparation", null, true).statusCode()).isEqualTo(200);
        String shipmentId = json.readTree(request("GET", "/api/orders/" + orderId, null, true).body())
                .get("shipment").get("id").asText();
        assertThat(request("POST", "/api/shipments/" + shipmentId + "/ready-for-pickup", null, true).statusCode())
                .isEqualTo(200);
        assertThat(request(
                "POST", "/api/shipments/" + shipmentId + "/pickup", "{\"pickedUpBy\":\"María\"}", true)
                .statusCode()).isEqualTo(200);
        assertThat(json.readTree(request("GET", "/api/orders/" + orderId, null, true).body())
                .get("status").asText()).isEqualTo("ENTREGADO");

        assertError(request("POST", "/api/orders", "{}", true), 400, "VALIDATION_FAILED");
        assertError(request("POST", "/api/orders", homeOrderBody(null, 0), true), 400, "VALIDATION_FAILED");
        assertError(request("POST", "/api/orders", homeOrderBody(null, 1)
                .replace(variantId, UUID.randomUUID().toString()), true), 400, "INVALID_REQUEST");
    }

    @Test
    void recordsPartialPaymentsAndVoidsErroneousEntriesWithTraceability() throws Exception {
        JsonNode created = json.readTree(request("POST", "/api/orders", homeOrderBody(null, 2), true).body());
        String orderId = created.get("id").asText();
        assertUnauthorized(request("GET", "/api/orders/" + orderId + "/payments", null, false));

        HttpResponse<String> first = request(
                "POST", "/api/orders/" + orderId + "/payments",
                """
                {"method":"OTHER","methodLabel":"Caja menor","amountReceivedCop":10000,
                 "reference":"REC-001","notes":"Anticipo inicial"}
                """,
                true);
        assertThat(first.statusCode()).isEqualTo(201);
        String firstPaymentId = json.readTree(first.body()).get("id").asText();
        assertThat(json.readTree(first.body()).get("notes").asText()).isEqualTo("Anticipo inicial");

        assertThat(request(
                "POST", "/api/orders/" + orderId + "/payments",
                "{\"method\":\"NEQUI\",\"amountReceivedCop\":20000}", true).statusCode()).isEqualTo(201);
        HttpResponse<String> overpayment = request(
                "POST", "/api/orders/" + orderId + "/payments",
                "{\"method\":\"CASH\",\"amountReceivedCop\":25001}", true);
        assertError(overpayment, 409, "OPERATION_NOT_ALLOWED");

        JsonNode partial = json.readTree(request("GET", "/api/orders/" + orderId, null, true).body());
        assertThat(partial.get("totalCop").asLong()).isEqualTo(55000);
        assertThat(partial.get("totalReceivedCop").asLong()).isEqualTo(30000);
        assertThat(partial.get("balanceDueCop").asLong()).isEqualTo(25000);
        assertThat(partial.get("paymentStatus").asText()).isEqualTo("PARCIAL");
        assertThat(partial.get("payments")).hasSize(2);
        JsonNode orderList = json.readTree(request("GET", "/api/orders?page=0&size=20", null, true).body());
        assertThat(orderList.get("content").get(0).get("totalReceivedCop").asLong()).isEqualTo(30000);
        assertThat(orderList.get("content").get(0).get("balanceDueCop").asLong()).isEqualTo(25000);
        assertThat(orderList.get("content").get(0).get("paymentStatus").asText()).isEqualTo("PARCIAL");

        HttpResponse<String> voidedResponse = request(
                "POST", "/api/payments/" + firstPaymentId + "/void",
                "{\"reason\":\"Registro duplicado; el dinero no se recibió\"}", true);
        assertThat(voidedResponse.statusCode()).isEqualTo(200);
        assertThat(json.readTree(voidedResponse.body()).get("status").asText()).isEqualTo("VOIDED");
        assertThat(json.readTree(voidedResponse.body()).get("voidReason").asText())
                .isEqualTo("Registro duplicado; el dinero no se recibió");
        JsonNode voidedOrder = json.readTree(request("GET", "/api/orders/" + orderId, null, true).body());
        assertThat(voidedOrder.get("totalReceivedCop").asLong()).isEqualTo(20000);
        assertThat(voidedOrder.get("balanceDueCop").asLong()).isEqualTo(35000);
        assertThat(voidedOrder.get("payments")).hasSize(2);
        boolean paymentRemainsInHistory = false;
        for (JsonNode payment : voidedOrder.get("payments")) {
            if (payment.get("id").asText().equals(firstPaymentId)) {
                paymentRemainsInHistory = true;
                assertThat(payment.get("voidReason").asText())
                        .isEqualTo("Registro duplicado; el dinero no se recibió");
            }
        }
        assertThat(paymentRemainsInHistory).isTrue();

        JsonNode paymentPage = json.readTree(request(
                "GET", "/api/orders/" + orderId + "/payments?page=0&size=1", null, true).body());
        assertThat(paymentPage.get("content")).hasSize(1);
        assertThat(paymentPage.get("totalElements").asLong()).isEqualTo(2);
        assertThat(request("GET", "/api/payments/" + firstPaymentId, null, true).statusCode()).isEqualTo(200);
        assertThat(request(
                "POST", "/api/payments/" + firstPaymentId + "/void",
                "{\"reason\":\"Segundo intento\"}", true).statusCode()).isEqualTo(409);
        assertThatThrownBy(() -> context.getBean(JdbcTemplate.class)
                .update("DELETE FROM payment WHERE id = ?", firstPaymentId))
                .hasRootCauseInstanceOf(SQLiteException.class);
    }

    @Test
    void validatesPaymentsAndSerializesConcurrentRequestsAgainstTheRemainingBalance() throws Exception {
        JsonNode created = json.readTree(request("POST", "/api/orders", homeOrderBody(null, 1), true).body());
        String orderId = created.get("id").asText();
        String paymentPath = "/api/orders/" + orderId + "/payments";

        assertUnauthorized(request("POST", paymentPath, "{\"method\":\"CASH\",\"amountReceivedCop\":1}", false));
        assertError(request("POST", paymentPath, "{\"method\":\"CASH\",\"amountReceivedCop\":0}", true),
                400, "VALIDATION_FAILED");
        assertError(request("POST", paymentPath, "{\"method\":\"CASH\",\"amountReceivedCop\":-1}", true),
                400, "VALIDATION_FAILED");
        assertError(request("POST", paymentPath,
                "{\"method\":\"OTHER\",\"amountReceivedCop\":100}", true), 400, "INVALID_REQUEST");

        HttpRequest firstRequest = HttpRequest.newBuilder(URI.create(baseUrl + paymentPath))
                .header("Content-Type", "application/json")
                .header("X-Ranik-Session", TOKEN)
                .POST(HttpRequest.BodyPublishers.ofString(
                        "{\"method\":\"TRANSFER\",\"amountReceivedCop\":20000}"))
                .build();
        HttpRequest secondRequest = HttpRequest.newBuilder(URI.create(baseUrl + paymentPath))
                .header("Content-Type", "application/json")
                .header("X-Ranik-Session", TOKEN)
                .POST(HttpRequest.BodyPublishers.ofString(
                        "{\"method\":\"CASH\",\"amountReceivedCop\":20000}"))
                .build();
        CompletableFuture<HttpResponse<String>> first = client.sendAsync(
                firstRequest, HttpResponse.BodyHandlers.ofString());
        CompletableFuture<HttpResponse<String>> second = client.sendAsync(
                secondRequest, HttpResponse.BodyHandlers.ofString());
        CompletableFuture.allOf(first, second).join();

        List<Integer> statuses = List.of(first.join().statusCode(), second.join().statusCode());
        assertThat(statuses).containsExactlyInAnyOrder(201, 409);
        JsonNode updated = json.readTree(request("GET", "/api/orders/" + orderId, null, true).body());
        assertThat(updated.get("totalReceivedCop").asLong()).isEqualTo(20000);
        assertThat(updated.get("balanceDueCop").asLong()).isEqualTo(10000);
        assertThat(updated.get("paymentStatus").asText()).isEqualTo("PARCIAL");
    }

    @Test
    void receivedPaymentsBlockCancellationButDoNotBlockDeliveryWithBalance() throws Exception {
        JsonNode created = json.readTree(request("POST", "/api/orders", homeOrderBody(null, 1), true).body());
        String orderId = created.get("id").asText();
        assertThat(request("POST", "/api/orders/" + orderId + "/payments",
                "{\"method\":\"CASH\",\"amountReceivedCop\":5000}", true).statusCode()).isEqualTo(201);
        assertThat(request("POST", "/api/orders/" + orderId + "/cancel",
                "{\"reason\":\"Prueba\"}", true).statusCode()).isEqualTo(409);
        assertThat(json.readTree(request("GET", "/api/orders/" + orderId, null, true).body())
                .get("status").asText()).isEqualTo("RECIBIDO");

        assertThat(request("POST", "/api/orders/" + orderId + "/confirm", null, true).statusCode()).isEqualTo(200);
        String shipmentId = json.readTree(request("GET", "/api/orders/" + orderId, null, true).body())
                .get("shipment").get("id").asText();
        assertThat(request("POST", "/api/orders/" + orderId + "/preparation", null, true).statusCode()).isEqualTo(200);
        assertThat(request("POST", "/api/orders/" + orderId + "/ready-for-shipment", null, true).statusCode())
                .isEqualTo(200);
        assertThat(request("POST", "/api/shipments/" + shipmentId + "/dispatch", "{}", true).statusCode())
                .isEqualTo(200);
        assertThat(request("POST", "/api/shipments/" + shipmentId + "/deliver", null, true).statusCode())
                .isEqualTo(200);
        JsonNode delivered = json.readTree(request("GET", "/api/orders/" + orderId, null, true).body());
        assertThat(delivered.get("status").asText()).isEqualTo("ENTREGADO");
        assertThat(delivered.get("paymentStatus").asText()).isEqualTo("PARCIAL");
        assertThat(delivered.get("balanceDueCop").asLong()).isEqualTo(25000);
    }

    @Test
    void treatsZeroTotalOrdersAsPaidWithoutAcceptingPayments() throws Exception {
        VariantFixture freeVariant = createVariant(UUID.randomUUID().toString().substring(0, 8));
        context.getBean(ProductVariantService.class).update(
                freeVariant.variantId(),
                new ProductVariantData("ORD-" + UUID.randomUUID().toString().substring(0, 8),
                        250, "GROUND", 0L, 0));
        HttpResponse<String> created = request(
                "POST",
                "/api/orders",
                """
                {
                  "customerId": null,
                  "buyerName": "Comprador de cortesía",
                  "buyerPhone": null,
                  "channel": "PRESENCIAL",
                  "deliveryMode": "PICKUP",
                  "shippingCop": 0,
                  "recipientName": null,
                  "recipientPhone": null,
                  "deliveryAddress": null,
                  "notes": null,
                  "items": [{"variantId":"%s","quantity":1}]
                }
                """.formatted(freeVariant.variantId()),
                true);
        assertThat(created.statusCode()).isEqualTo(201);
        JsonNode order = json.readTree(created.body());
        assertThat(order.get("totalCop").asLong()).isZero();
        assertThat(order.get("totalReceivedCop").asLong()).isZero();
        assertThat(order.get("balanceDueCop").asLong()).isZero();
        assertThat(order.get("paymentStatus").asText()).isEqualTo("PAGADO");
        assertThat(request("POST", "/api/orders/" + order.get("id").asText() + "/payments",
                "{\"method\":\"CASH\",\"amountReceivedCop\":1}", true).statusCode()).isEqualTo(409);
    }

    @Test
    void reportsUseOrderAndReceiptDatesExcludeVoidedPaymentsAndApplyCurrentInventoryRules() throws Exception {
        LocalDate today = LocalDate.now(BUSINESS_ZONE);
        String range = "?from=" + today + "&to=" + today;
        assertUnauthorized(request("GET", "/api/dashboard" + range, null, false));

        JsonNode created = json.readTree(request("POST", "/api/orders", homeOrderBody(null, 2), true).body());
        String orderId = created.get("id").asText();
        assertThat(request("POST", "/api/orders/" + orderId + "/payments",
                "{\"method\":\"CASH\",\"amountReceivedCop\":10000}", true).statusCode()).isEqualTo(201);
        JsonNode erroneousPayment = json.readTree(request("POST", "/api/orders/" + orderId + "/payments",
                "{\"method\":\"TRANSFER\",\"amountReceivedCop\":5000}", true).body());
        assertThat(request("POST", "/api/payments/" + erroneousPayment.get("id").asText() + "/void",
                "{\"reason\":\"Registro de prueba no recibido\"}", true).statusCode()).isEqualTo(200);

        JsonNode nextDayOrder = json.readTree(
                request("POST", "/api/orders", homeOrderBody(null, 1), true).body());
        long nextDayStart = today.plusDays(1).atStartOfDay(BUSINESS_ZONE).toInstant().toEpochMilli();
        context.getBean(JdbcTemplate.class).update(
                "UPDATE customer_order SET placed_at = ? WHERE id = ?",
                nextDayStart,
                nextDayOrder.get("id").asText());

        VariantFixture lowStock = createVariant(UUID.randomUUID().toString().substring(0, 8));
        context.getBean(InventoryService.class).recordMovement(
                lowStock.variantId(), InventoryMovementType.RECEIPT, 1, "Existencia baja", null, null, null);
        createVariant(UUID.randomUUID().toString().substring(0, 8));

        JsonNode dashboard = json.readTree(request("GET", "/api/dashboard" + range, null, true).body());
        assertThat(dashboard.get("orderCount").asLong()).isEqualTo(1);
        assertThat(dashboard.get("salesTotalCop").asText()).isEqualTo("55000");
        assertThat(dashboard.get("receivedTotalCop").asText()).isEqualTo("10000");
        assertThat(dashboard.get("receivableTotalCop").asText()).isEqualTo("45000");
        assertThat(dashboard.get("pendingOrderCount").asLong()).isEqualTo(1);
        assertThat(dashboard.get("lowStockVariantCount").asLong()).isEqualTo(1);
        assertThat(dashboard.get("outOfStockVariantCount").asLong()).isEqualTo(1);

        JsonNode sales = json.readTree(request(
                "GET", "/api/reports/sales" + range + "&page=0&size=10", null, true).body());
        assertThat(sales.get("orderCount").asLong()).isEqualTo(1);
        assertThat(sales.get("salesTotalCop").asText()).isEqualTo("55000");
        assertThat(sales.get("orders").get("content")).hasSize(1);
        assertThat(sales.get("orders").get("content").get(0).get("id").asText()).isEqualTo(orderId);

        JsonNode receipts = json.readTree(request(
                "GET", "/api/reports/receipts" + range + "&page=0&size=10", null, true).body());
        assertThat(receipts.get("paymentCount").asLong()).isEqualTo(1);
        assertThat(receipts.get("receivedTotalCop").asText()).isEqualTo("10000");
        assertThat(receipts.get("payments").get("content")).hasSize(1);

        JsonNode receivables = json.readTree(request(
                "GET", "/api/reports/receivables" + range + "&page=0&size=10", null, true).body());
        assertThat(receivables.get("orderCount").asLong()).isEqualTo(1);
        assertThat(receivables.get("totalBalanceDueCop").asText()).isEqualTo("45000");
        assertThat(receivables.get("orders").get("content").get(0).get("buyerNameSnapshot").asText())
                .isEqualTo("Comprador ocasional");

        JsonNode inventory = json.readTree(request(
                "GET", "/api/reports/inventory?page=0&size=1", null, true).body());
        assertThat(inventory.get("variantCount").asLong()).isEqualTo(3);
        assertThat(inventory.get("lowStockVariantCount").asLong()).isEqualTo(1);
        assertThat(inventory.get("outOfStockVariantCount").asLong()).isEqualTo(1);
        assertThat(inventory.get("variants").get("content")).hasSize(1);
        assertThat(request("GET", "/api/reports/sales?from=" + today.plusDays(1) + "&to=" + today,
                null, true).statusCode()).isEqualTo(400);
        assertThat(request("GET", "/api/reports/inventory?page=0&size=101", null, true).statusCode())
                .isEqualTo(400);
    }

    private VariantFixture createVariant(String suffix) {
        ProductCategory category = context.getBean(CategoryService.class)
                .create(new CategoryData("Pedidos " + suffix, null));
        ProductBase product = context.getBean(ProductBaseService.class).create(
                category.getId(),
                new ProductBaseData("Café pedido " + suffix, null, null, null, null, null, null, null));
        ProductVariant variant = context.getBean(ProductVariantService.class).create(
                product.getId(),
                new ProductVariantData("ORD-" + suffix, 250, "GROUND", 25000L, 2));
        return new VariantFixture(variant.getId(), product.getId());
    }

    private String homeOrderBody(String customerId, int quantity) {
        return homeOrderBodyWithLines(
                customerId,
                "{\"variantId\":\"" + variantId + "\",\"quantity\":" + quantity + "}");
    }

    private String homeOrderBodyWithLines(String customerId, String lines) {
        return """
                {
                  "customerId": %s,
                  "buyerName": %s,
                  "buyerPhone": null,
                  "channel": "WHATSAPP",
                  "deliveryMode": "HOME",
                  "shippingCop": 5000,
                  "recipientName": "Destinatario",
                  "recipientPhone": "+57 300 111 2233",
                  "deliveryAddress": "Calle 1 # 2-3",
                  "notes": "Prueba",
                  "items": [%s]
                }
                """.formatted(
                customerId == null ? "null" : "\"" + customerId + "\"",
                customerId == null ? "\"Comprador ocasional\"" : "null",
                lines);
    }

    private HttpResponse<String> request(String method, String path, String body, boolean authenticated)
            throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .header("Content-Type", "application/json");
        if (authenticated) request.header("X-Ranik-Session", TOKEN);
        if (body == null) request.method(method, HttpRequest.BodyPublishers.noBody());
        else request.method(method, HttpRequest.BodyPublishers.ofString(body));
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private void assertUnauthorized(HttpResponse<String> response) throws Exception {
        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(json.readTree(response.body()).get("code").asText()).isEqualTo("UNAUTHORIZED");
    }

    private void assertError(HttpResponse<String> response, int status, String code) throws Exception {
        assertThat(response.statusCode()).isEqualTo(status);
        JsonNode error = json.readTree(response.body());
        assertThat(error.get("code").asText()).isEqualTo(code);
        assertThat(error.get("message").asText()).isNotBlank();
        assertThat(error.has("details")).isTrue();
    }

    private record VariantFixture(String variantId, String productId) {
    }
}
