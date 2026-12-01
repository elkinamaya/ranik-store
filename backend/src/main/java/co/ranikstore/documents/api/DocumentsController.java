package co.ranikstore.documents.api;

import co.ranikstore.documents.application.ReceiptDocumentService;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/documents")
public class DocumentsController {

    private final ReceiptDocumentService documents;

    public DocumentsController(ReceiptDocumentService documents) {
        this.documents = documents;
    }

    @GetMapping(value = "/orders/{orderId}.pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> order(@PathVariable String orderId) {
        return pdf(documents.orderPdf(orderId));
    }

    @GetMapping(value = "/payments/{paymentId}.pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> payment(@PathVariable String paymentId) {
        return pdf(documents.paymentPdf(paymentId));
    }

    @GetMapping(value = "/shipments/{shipmentId}.pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> delivery(@PathVariable String shipmentId) {
        return pdf(documents.deliveryPdf(shipmentId));
    }

    private ResponseEntity<byte[]> pdf(byte[] content) {
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff")
                .body(content);
    }
}
