package co.ranikstore.documents.rendering;

import co.ranikstore.orders.api.dto.response.CustomerOrderDetailResponse;
import co.ranikstore.orders.api.dto.response.OrderItemResponse;
import co.ranikstore.orders.api.dto.response.ShipmentResponse;
import co.ranikstore.payments.domain.PaymentStatus;
import co.ranikstore.payments.api.dto.response.PaymentResponse;
import co.ranikstore.payments.persistence.Payment;
import co.ranikstore.storeconfig.api.dto.response.StoreProfileResponse;
import co.ranikstore.storeconfig.persistence.StoreLogoStorage.StoredLogo;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetEncoder;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.stereotype.Component;

@Component
public class ReceiptPdfRenderer {

    private static final float MARGIN = 42;
    private static final float FOOTER_HEIGHT = 36;
    private static final float CONTENT_WIDTH = PDRectangle.LETTER.getWidth() - 2 * MARGIN;
    private static final Color ESPRESSO = new Color(0x3B2418);
    private static final Color ROASTED = new Color(0x6F4E37);
    private static final Color BEIGE = new Color(0xD8C3A5);
    private static final Color MUTED = new Color(0x5C5148);
    private static final String NON_FISCAL_NOTICE =
            "Comprobante comercial informativo. No es factura electrónica ni documento fiscal.";
    private static final Charset WINDOWS_1252 = Charset.forName("windows-1252");
    private static final Locale COLOMBIAN = Locale.forLanguageTag("es-CO");

    private final PDFont regular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    private final PDFont bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);

    public byte[] renderOrder(
            CustomerOrderDetailResponse order, StoreProfileResponse profile, StoredLogo logo) {
        return render("COMPROBANTE DE PEDIDO", order.orderNumber(), profile, logo, page -> {
            page.section("Datos del pedido");
            page.field("Pedido", order.orderNumber());
            page.field("Fecha", dateTime(order.placedAt(), profile));
            page.field("Estado", orderStatus(order.status()));
            page.field("Canal", channel(order.channel()));
            page.field("Modalidad de entrega", deliveryMode(order.deliveryMode()));
            page.field("Cliente", order.buyerNameSnapshot());
            page.field("Teléfono", order.buyerPhoneSnapshot());
            if ("HOME".equals(order.deliveryMode())) {
                page.field("Destinatario", order.recipientNameSnapshot());
                page.field("Teléfono de entrega", order.recipientPhoneSnapshot());
                page.field("Dirección", order.deliveryAddressSnapshot());
                page.optionalField("Ciudad", order.deliveryCitySnapshot());
                page.optionalField("Barrio", order.deliveryNeighborhoodSnapshot());
            }

            page.section("Productos");
            int line = 1;
            for (OrderItemResponse item : order.items()) {
                page.item(line++, item);
            }

            page.section("Totales");
            page.field("Subtotal", money(order.subtotalCop()));
            page.field("Envío", money(order.shippingCop()));
            page.total("Total del pedido", money(order.totalCop()));
            page.field("Estado de pago", paymentStatus(order.paymentStatus()));
            page.field("Total recibido", money(order.totalReceivedCop()));
            page.field("Saldo pendiente actual", money(order.balanceDueCop()));

            page.section("Pagos recibidos");
            List<PaymentResponse> receivedPayments = order.payments().stream()
                    .filter(payment -> PaymentStatus.RECEIVED.name().equals(payment.status()))
                    .toList();
            if (receivedPayments.isEmpty()) {
                page.paragraph("Sin pagos recibidos.", 10, regular, MUTED);
            } else {
                for (PaymentResponse payment : receivedPayments) {
                    page.paragraph(
                            dateTime(payment.receivedAt(), profile) + " · "
                                    + paymentMethod(payment.method(), payment.methodLabel())
                                    + " · " + money(payment.amountReceivedCop()),
                            9,
                            regular,
                            ESPRESSO);
                }
            }
            page.optionalField("Notas", order.notes());
        });
    }

    public byte[] renderPayment(
            Payment payment,
            CustomerOrderDetailResponse order,
            StoreProfileResponse profile,
            StoredLogo logo) {
        return render("COMPROBANTE DE PAGO", order.orderNumber(), profile, logo, page -> {
            page.section("Pedido");
            page.field("Pedido", order.orderNumber());
            page.field("Fecha del pedido", dateTime(order.placedAt(), profile));
            page.field("Estado actual del pedido", orderStatus(order.status()));
            page.field("Cliente", order.buyerNameSnapshot());
            page.field("Teléfono", order.buyerPhoneSnapshot());
            page.field("Modalidad de entrega", deliveryMode(order.deliveryMode()));

            page.section("Pago recibido");
            page.field("Fecha de recepción", dateTime(payment.getReceivedAt(), profile));
            page.field(
                    "Método",
                    paymentMethod(payment.getMethod().name(),
                            payment.getMethodLabel()));
            page.field("Importe recibido", money(payment.getAmountReceivedCop()));
            page.optionalField("Referencia", payment.getReference());
            if (payment.getBalanceAfterCop() == null) {
                page.field(
                        "Saldo pendiente después del pago",
                        "No disponible (pago registrado antes de V10; no se reconstruye).");
            } else {
                page.field("Saldo pendiente después del pago", money(payment.getBalanceAfterCop()));
            }
        });
    }

    public byte[] renderDelivery(
            ShipmentResponse shipment,
            CustomerOrderDetailResponse order,
            StoreProfileResponse profile,
            StoredLogo logo) {
        return render("RESUMEN DE ENTREGA", order.orderNumber(), profile, logo, page -> {
            page.section("Pedido y destinatario");
            page.field("Pedido", order.orderNumber());
            page.field("Fecha del pedido", dateTime(order.placedAt(), profile));
            page.field("Cliente", order.buyerNameSnapshot());
            page.field("Teléfono del cliente", order.buyerPhoneSnapshot());
            page.field("Modalidad", deliveryMode(order.deliveryMode()));
            if ("HOME".equals(order.deliveryMode())) {
                page.field("Destinatario", order.recipientNameSnapshot());
                page.field("Teléfono de entrega", order.recipientPhoneSnapshot());
                page.field("Dirección", order.deliveryAddressSnapshot());
                page.optionalField("Ciudad", order.deliveryCitySnapshot());
                page.optionalField("Barrio", order.deliveryNeighborhoodSnapshot());
                page.optionalField("Transportadora", shipment.carrierName());
                page.optionalField("Número de guía", shipment.trackingNumber());
            } else if (shipment.pickedUpBy() != null) {
                page.field("Recibió en tienda", shipment.pickedUpBy());
            }
            page.field("Estado del pedido", orderStatus(order.status()));
            page.field("Estado de entrega", shipmentStatus(shipment.status()));
            page.optionalField("Fecha de despacho", dateTime(shipment.shippedAt(), profile));
            page.optionalField("Fecha de entrega o recogida", dateTime(shipment.deliveredAt(), profile));

            page.section("Productos");
            int line = 1;
            for (OrderItemResponse item : order.items()) {
                page.item(line++, item);
            }
            page.optionalField("Notas de entrega", shipment.notes());
        });
    }

    private byte[] render(
            String title,
            String documentReference,
            StoreProfileResponse profile,
            StoredLogo logo,
            PdfBody body) {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            Layout page = new Layout(document, title, profile, logo);
            body.write(page);
            page.optionalField("Datos para comprobantes", profile.receiptDetails());
            page.finish();
            document.save(output);
            return output.toByteArray();
        } catch (IOException exception) {
            throw new PdfGenerationException(
                    "No fue posible generar el comprobante PDF " + documentReference + ".", exception);
        }
    }

    private static String money(Long amount) {
        NumberFormat format = NumberFormat.getIntegerInstance(COLOMBIAN);
        format.setMinimumFractionDigits(0);
        format.setMaximumFractionDigits(0);
        return "COP " + format.format(amount);
    }

    private static String dateTime(Instant instant, StoreProfileResponse profile) {
        if (instant == null) return "No disponible";
        String pattern = "YYYY-MM-DD".equals(profile.dateFormat()) ? "yyyy-MM-dd HH:mm" : "dd/MM/yyyy HH:mm";
        return DateTimeFormatter.ofPattern(pattern, COLOMBIAN)
                .withZone(ZoneId.of(profile.timezone()))
                .format(instant);
    }

    private static String orderStatus(String status) {
        return switch (status) {
            case "RECIBIDO" -> "Recibido";
            case "CONFIRMADO" -> "Confirmado";
            case "EN_PREPARACION" -> "En preparación";
            case "LISTO_PARA_ENVIO" -> "Listo para envío";
            case "ENVIADO" -> "Enviado";
            case "ENTREGADO" -> "Entregado";
            case "LISTO_PARA_RECOGIDA" -> "Listo para recoger";
            case "CANCELADO" -> "Cancelado";
            default -> status;
        };
    }

    private static String paymentStatus(String status) {
        return switch (status) {
            case "SIN_PAGO" -> "Sin pago";
            case "PARCIAL" -> "Pago parcial";
            case "PAGADO" -> "Pagado";
            default -> status;
        };
    }

    private static String channel(String channel) {
        return "WHATSAPP".equals(channel) ? "WhatsApp" : "Presencial";
    }

    private static String deliveryMode(String mode) {
        return "HOME".equals(mode) ? "Envío a domicilio" : "Recogida en tienda";
    }

    private static String shipmentStatus(String status) {
        return switch (status) {
            case "PENDING" -> "Pendiente";
            case "IN_TRANSIT" -> "En tránsito";
            case "DELIVERED" -> "Entregado";
            case "INCIDENT" -> "Novedad";
            case "READY_FOR_PICKUP" -> "Listo para recoger";
            case "PICKED_UP" -> "Recogido";
            case "CANCELLED" -> "Cancelado";
            default -> status;
        };
    }

    private static String paymentMethod(String method, String label) {
        return switch (method) {
            case "CASH" -> "Efectivo";
            case "TRANSFER" -> "Transferencia";
            case "NEQUI" -> "Nequi";
            case "OTHER" -> label == null ? "Otro" : label;
            default -> method;
        };
    }

    @FunctionalInterface
    private interface PdfBody {
        void write(Layout page) throws IOException;
    }

    private final class Layout {

        private final PDDocument document;
        private final String title;
        private final StoreProfileResponse profile;
        private final PDImageXObject logo;
        private PDPageContentStream stream;
        private float y;

        private Layout(
                PDDocument document, String title, StoreProfileResponse profile, StoredLogo storedLogo)
                throws IOException {
            this.document = document;
            this.title = title;
            this.profile = profile;
            this.logo = storedLogo == null
                    ? null
                    : PDImageXObject.createFromByteArray(document, storedLogo.bytes(), "store-logo");
            openPage();
        }

        private void section(String heading) throws IOException {
            ensureSpace(28);
            stream.setStrokingColor(BEIGE);
            stream.setLineWidth(0.7f);
            stream.moveTo(MARGIN, y - 3);
            stream.lineTo(PDRectangle.LETTER.getWidth() - MARGIN, y - 3);
            stream.stroke();
            y -= 18;
            paragraph(heading, 11, bold, ROASTED);
            y -= 4;
        }

        private void field(String label, String value) throws IOException {
            if (value == null || value.isBlank()) return;
            ensureSpace(30);
            paragraph(label, 8, bold, MUTED);
            paragraph(value, 10, regular, ESPRESSO);
            y -= 5;
        }

        private void optionalField(String label, String value) throws IOException {
            if (value != null && !value.isBlank()) field(label, value);
        }

        private void total(String label, String value) throws IOException {
            ensureSpace(24);
            stream.setNonStrokingColor(ESPRESSO);
            stream.addRect(MARGIN, y - 5, CONTENT_WIDTH, 20);
            stream.fill();
            draw(label, MARGIN + 8, y + 1, 10, bold, Color.WHITE);
            draw(value, PDRectangle.LETTER.getWidth() - MARGIN - textWidth(value, bold, 10) - 8,
                    y + 1, 10, bold, Color.WHITE);
            y -= 23;
        }

        private void item(int lineNumber, OrderItemResponse item) throws IOException {
            ensureSpace(54);
            paragraph(lineNumber + ". " + item.productNameSnapshot(), 10, bold, ESPRESSO);
            paragraph(
                    "SKU: " + item.skuSnapshot() + " · " + item.presentationGrams() + " g · "
                            + ("GROUND".equals(item.grindMode()) ? "Molido" : "Grano"),
                    8,
                    regular,
                    MUTED);
            paragraph(
                    "Cantidad: " + item.quantity() + " · Unitario: " + money(item.unitPriceCop())
                            + " · Total: " + money(item.lineTotalCop()),
                    9,
                    regular,
                    ESPRESSO);
            y -= 7;
        }

        private void paragraph(String text, float size, PDFont font, Color color) throws IOException {
            for (String line : wrap(text, font, size, CONTENT_WIDTH)) {
                ensureSpace(size + 4);
                draw(line, MARGIN, y, size, font, color);
                y -= size + 3;
            }
        }

        private void ensureSpace(float height) throws IOException {
            if (y - height < FOOTER_HEIGHT + 8) openPage();
        }

        private void openPage() throws IOException {
            finishPage();
            PDPage newPage = new PDPage(PDRectangle.LETTER);
            document.addPage(newPage);
            stream = new PDPageContentStream(document, newPage);

            float headerY = PDRectangle.LETTER.getHeight() - MARGIN;
            headerY = drawWrapped(profile.commercialName(), MARGIN, headerY, CONTENT_WIDTH - 100, 15, bold, ESPRESSO);
            List<String> contact = new ArrayList<>();
            String phone = profile.phone() == null ? null : "Tel. " + profile.phone();
            String whatsapp = profile.whatsapp() == null ? null : "WhatsApp " + profile.whatsapp();
            if (phone != null && whatsapp != null) contact.add(phone + " · " + whatsapp);
            else if (phone != null) contact.add(phone);
            else if (whatsapp != null) contact.add(whatsapp);
            String address = profile.address();
            String city = profile.city();
            String department = profile.department();
            String locality = String.join(", ", List.of(
                    city == null ? "" : city,
                    department == null ? "" : department)).replaceAll("^, |, $", "");
            if (address != null && !locality.isBlank()) contact.add(address + " · " + locality);
            else if (address != null) contact.add(address);
            else if (!locality.isBlank()) contact.add(locality);
            for (String line : contact) {
                headerY = drawWrapped(line, MARGIN, headerY - 2, CONTENT_WIDTH - 100, 8, regular, MUTED);
            }
            if (logo != null) {
                float maxWidth = 75;
                float maxHeight = 54;
                float ratio = Math.min(maxWidth / logo.getWidth(), maxHeight / logo.getHeight());
                float width = logo.getWidth() * ratio;
                float height = logo.getHeight() * ratio;
                stream.drawImage(
                        logo,
                        PDRectangle.LETTER.getWidth() - MARGIN - width,
                        PDRectangle.LETTER.getHeight() - MARGIN - height + 10,
                        width,
                        height);
            }
            stream.setStrokingColor(BEIGE);
            stream.setLineWidth(1);
            stream.moveTo(MARGIN, headerY - 7);
            stream.lineTo(PDRectangle.LETTER.getWidth() - MARGIN, headerY - 7);
            stream.stroke();
            headerY -= 28;
            draw(title, MARGIN, headerY, 14, bold, ESPRESSO);
            headerY -= 15;
            draw(NON_FISCAL_NOTICE, MARGIN, headerY, 8, regular, MUTED);
            y = headerY - 22;
        }

        private float drawWrapped(
                String text, float x, float startY, float maxWidth, float size, PDFont font, Color color)
                throws IOException {
            float lineY = startY;
            for (String line : wrap(text, font, size, maxWidth)) {
                draw(line, x, lineY, size, font, color);
                lineY -= size + 2;
            }
            return lineY;
        }

        private void draw(
                String value, float x, float baseline, float size, PDFont font, Color color) throws IOException {
            if (value.isEmpty()) return;
            stream.beginText();
            stream.setNonStrokingColor(color);
            stream.setFont(font, size);
            stream.newLineAtOffset(x, baseline);
            stream.showText(pdfSafe(value));
            stream.endText();
        }

        private void finishPage() throws IOException {
            if (stream == null) return;
            stream.setStrokingColor(BEIGE);
            stream.setLineWidth(0.5f);
            stream.moveTo(MARGIN, FOOTER_HEIGHT);
            stream.lineTo(PDRectangle.LETTER.getWidth() - MARGIN, FOOTER_HEIGHT);
            stream.stroke();
            draw(NON_FISCAL_NOTICE, MARGIN, 22, 7, regular, MUTED);
            stream.close();
            stream = null;
        }

        private void finish() throws IOException {
            finishPage();
        }
    }

    private static List<String> wrap(String raw, PDFont font, float size, float width) throws IOException {
        String value = pdfSafe(raw).replace('\r', ' ').replace('\n', ' ').replace('\t', ' ').strip();
        if (value.isEmpty()) return List.of("");
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : value.split("\\s+")) {
            String candidate = line.isEmpty() ? word : line + " " + word;
            if (textWidth(candidate, font, size) <= width) {
                line.setLength(0);
                line.append(candidate);
                continue;
            }
            if (!line.isEmpty()) {
                lines.add(line.toString());
                line.setLength(0);
            }
            appendLongWord(lines, line, word, font, size, width);
        }
        if (!line.isEmpty()) lines.add(line.toString());
        return lines;
    }

    private static void appendLongWord(
            List<String> lines, StringBuilder line, String word, PDFont font, float size, float width)
            throws IOException {
        for (int offset = 0; offset < word.length();) {
            int codePoint = word.codePointAt(offset);
            String next = new String(Character.toChars(codePoint));
            String candidate = line + next;
            if (!line.isEmpty() && textWidth(candidate, font, size) > width) {
                lines.add(line.toString());
                line.setLength(0);
            }
            line.append(next);
            offset += Character.charCount(codePoint);
        }
    }

    private static float textWidth(String value, PDFont font, float size) throws IOException {
        return font.getStringWidth(value) * size / 1000;
    }

    private static String pdfSafe(String value) {
        CharsetEncoder encoder = WINDOWS_1252.newEncoder();
        StringBuilder result = new StringBuilder(value.length());
        for (int offset = 0; offset < value.length();) {
            int codePoint = value.codePointAt(offset);
            String character = new String(Character.toChars(codePoint));
            if (Character.isISOControl(codePoint)) {
                result.append(' ');
            } else if (encoder.canEncode(character)) {
                result.append(character);
            } else {
                result.append('?');
            }
            offset += Character.charCount(codePoint);
        }
        return result.toString();
    }
}
