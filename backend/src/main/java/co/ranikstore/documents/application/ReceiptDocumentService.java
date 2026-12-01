package co.ranikstore.documents.application;

import co.ranikstore.documents.rendering.ReceiptPdfRenderer;
import co.ranikstore.orders.api.dto.response.CustomerOrderDetailResponse;
import co.ranikstore.orders.api.dto.response.ShipmentResponse;
import co.ranikstore.orders.service.CustomerOrderService;
import co.ranikstore.payments.domain.PaymentStatus;
import co.ranikstore.payments.persistence.Payment;
import co.ranikstore.payments.service.PaymentService;
import co.ranikstore.payments.service.exception.PaymentRuleViolationException;
import co.ranikstore.storeconfig.api.dto.response.StoreProfileResponse;
import co.ranikstore.storeconfig.persistence.StoreLogoStorage.StoredLogo;
import co.ranikstore.storeconfig.service.StoreProfileService;
import org.springframework.stereotype.Service;

@Service
public class ReceiptDocumentService {

    private final CustomerOrderService orders;
    private final PaymentService payments;
    private final StoreProfileService storeProfiles;
    private final ReceiptPdfRenderer renderer;

    public ReceiptDocumentService(
            CustomerOrderService orders,
            PaymentService payments,
            StoreProfileService storeProfiles,
            ReceiptPdfRenderer renderer) {
        this.orders = orders;
        this.payments = payments;
        this.storeProfiles = storeProfiles;
        this.renderer = renderer;
    }

    public byte[] orderPdf(String orderId) {
        CustomerOrderDetailResponse order = orders.getDetail(orderId);
        StoreProfileResponse profile = storeProfiles.get();
        return renderer.renderOrder(order, profile, loadLogo(profile));
    }

    public byte[] paymentPdf(String paymentId) {
        Payment payment = payments.get(paymentId).payment();
        if (payment.getStatus() != PaymentStatus.RECEIVED) {
            throw new PaymentRuleViolationException(
                    "No se genera comprobante para un registro de pago anulado.");
        }
        CustomerOrderDetailResponse order = orders.getDetail(payment.getOrder().getId());
        StoreProfileResponse profile = storeProfiles.get();
        return renderer.renderPayment(payment, order, profile, loadLogo(profile));
    }

    public byte[] deliveryPdf(String shipmentId) {
        ShipmentResponse shipment = orders.requireShipment(shipmentId);
        CustomerOrderDetailResponse order = orders.getDetail(shipment.orderId());
        StoreProfileResponse profile = storeProfiles.get();
        return renderer.renderDelivery(shipment, order, profile, loadLogo(profile));
    }

    private StoredLogo loadLogo(StoreProfileResponse profile) {
        return profile.hasLogo() ? storeProfiles.logo() : null;
    }
}
