package co.ranikstore.orders.service;

import co.ranikstore.catalog.persistence.ProductVariant;
import co.ranikstore.catalog.persistence.ProductVariant.GrindMode;
import co.ranikstore.catalog.persistence.ProductVariantRepository;
import co.ranikstore.customers.persistence.Customer;
import co.ranikstore.customers.persistence.CustomerRepository;
import co.ranikstore.inventory.persistence.InventoryReservation;
import co.ranikstore.inventory.persistence.InventoryReservationRepository;
import co.ranikstore.inventory.service.InventoryService;
import co.ranikstore.orders.domain.CustomerOrderStatus;
import co.ranikstore.orders.domain.DeliveryMode;
import co.ranikstore.orders.domain.OrderChannel;
import co.ranikstore.orders.domain.ReservationStatus;
import co.ranikstore.orders.domain.ShipmentStatus;
import co.ranikstore.orders.api.dto.response.CustomerOrderDetailResponse;
import co.ranikstore.orders.api.dto.response.CustomerOrderSummaryResponse;
import co.ranikstore.orders.api.dto.response.OrderItemResponse;
import co.ranikstore.orders.api.dto.response.OrderStatusHistoryResponse;
import co.ranikstore.orders.api.dto.response.OrderVariantOptionResponse;
import co.ranikstore.orders.api.dto.response.ShipmentResponse;
import co.ranikstore.orders.persistence.CustomerOrder;
import co.ranikstore.orders.persistence.CustomerOrderRepository;
import co.ranikstore.orders.persistence.OrderItem;
import co.ranikstore.orders.persistence.OrderItemRepository;
import co.ranikstore.orders.persistence.OrderStatusHistory;
import co.ranikstore.orders.persistence.OrderStatusHistoryRepository;
import co.ranikstore.orders.persistence.Shipment;
import co.ranikstore.orders.persistence.ShipmentRepository;
import co.ranikstore.orders.service.exception.InvalidOrderDataException;
import co.ranikstore.orders.service.exception.OrderNotFoundException;
import co.ranikstore.orders.service.exception.OrderRuleViolationException;
import co.ranikstore.orders.service.exception.ShipmentNotFoundException;
import co.ranikstore.payments.domain.PaymentBalance;
import co.ranikstore.payments.service.PaymentService;
import java.sql.SQLException;
import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.DateTimeException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerOrderService {

    private static final int WRITE_RETRIES = 3;
    private static final int MAX_SEARCH_LENGTH = 160;

    private final CustomerOrderRepository orders;
    private final OrderItemRepository orderItems;
    private final OrderStatusHistoryRepository history;
    private final ShipmentRepository shipments;
    private final InventoryReservationRepository reservations;
    private final ProductVariantRepository variants;
    private final CustomerRepository customers;
    private final InventoryService inventory;
    private final PaymentService payments;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate writeTransaction;

    public CustomerOrderService(
            CustomerOrderRepository orders,
            OrderItemRepository orderItems,
            OrderStatusHistoryRepository history,
            ShipmentRepository shipments,
            InventoryReservationRepository reservations,
            ProductVariantRepository variants,
            CustomerRepository customers,
            InventoryService inventory,
            PaymentService payments,
            JdbcTemplate jdbc,
            PlatformTransactionManager transactionManager) {
        this.orders = orders;
        this.orderItems = orderItems;
        this.history = history;
        this.shipments = shipments;
        this.reservations = reservations;
        this.variants = variants;
        this.customers = customers;
        this.inventory = inventory;
        this.payments = payments;
        this.jdbc = jdbc;
        this.writeTransaction = new TransactionTemplate(transactionManager);
        this.writeTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public String create(OrderData data) {
        return write(() -> {
            OrderContent content = buildContent(data);
            CustomerOrder order = new CustomerOrder(
                    newOrderNumber(),
                    content.customer(),
                    content.buyerName(),
                    content.buyerPhone(),
                    CustomerOrderStatus.RECIBIDO,
                    content.channel(),
                    content.deliveryMode(),
                    content.subtotal(),
                    content.shipping(),
                    content.total(),
                    content.recipientName(),
                    content.recipientPhone(),
                    content.deliveryAddress(),
                    content.deliveryCity(),
                    content.deliveryNeighborhood(),
                    content.notes());
            orders.saveAndFlush(order);
            saveItems(order, content.lines());
            history.saveAndFlush(new OrderStatusHistory(
                    order, null, CustomerOrderStatus.RECIBIDO, Instant.now(), "Pedido creado", "USER"));
            return order.getId();
        });
    }

    public String update(String orderId, OrderData data) {
        String id = requireUuid(orderId);
        return write(() -> {
            lockOrder(id);
            CustomerOrder order = requireOrder(id);
            requireStatus(order, CustomerOrderStatus.RECIBIDO);
            OrderContent content = buildContent(data);
            order.updateContent(
                    content.customer(),
                    content.buyerName(),
                    content.buyerPhone(),
                    content.channel(),
                    content.deliveryMode(),
                    content.subtotal(),
                    content.shipping(),
                    content.total(),
                    content.recipientName(),
                    content.recipientPhone(),
                    content.deliveryAddress(),
                    content.deliveryCity(),
                    content.deliveryNeighborhood(),
                    content.notes());
            orders.saveAndFlush(order);
            orderItems.deleteAllByOrder_Id(id);
            orderItems.flush();
            saveItems(order, content.lines());
            return id;
        });
    }

    @Transactional(readOnly = true)
    public Page<CustomerOrderSummaryResponse> list(
            String search,
            String status,
            String customerId,
            LocalDate from,
            LocalDate to,
            Pageable pageable) {
        String normalizedSearch = normalizeSearch(search);
        CustomerOrderStatus orderStatus = status == null || status.isBlank()
                ? null
                : enumValue(CustomerOrderStatus.class, status, "El estado del pedido no es válido.");
        String normalizedCustomerId = customerId == null || customerId.isBlank()
                ? null
                : requireUuid(customerId);
        if (from != null && to != null && from.isAfter(to)) {
            throw new InvalidOrderDataException("La fecha inicial debe ser anterior o igual a la fecha final.");
        }
        Instant start = from == null ? null : from.atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant endExclusive = null;
        if (to != null) {
            try {
                endExclusive = to.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
            } catch (DateTimeException exception) {
                throw new InvalidOrderDataException("La fecha final no es válida.");
            }
        }

        final Instant finalEndExclusive = endExclusive;
        Specification<CustomerOrder> specification = (root, query, builder) -> {
            List<jakarta.persistence.criteria.Predicate> predicates = new ArrayList<>();
            if (normalizedSearch != null) {
                String pattern = "%" + escapeLike(normalizedSearch) + "%";
                predicates.add(builder.or(
                        builder.like(builder.lower(root.get("orderNumber")), pattern, '\\'),
                        builder.like(builder.lower(root.get("buyerNameSnapshot")), pattern, '\\'),
                        builder.like(builder.lower(root.get("buyerPhoneSnapshot")), pattern, '\\')));
            }
            if (orderStatus != null) predicates.add(builder.equal(root.get("status"), orderStatus));
            if (normalizedCustomerId != null) {
                predicates.add(builder.equal(root.get("customer").get("id"), normalizedCustomerId));
            }
            if (start != null) predicates.add(builder.greaterThanOrEqualTo(root.get("placedAt"), start));
            if (finalEndExclusive != null) {
                predicates.add(builder.lessThan(root.get("placedAt"), finalEndExclusive));
            }
            return builder.and(predicates.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
        Page<CustomerOrder> orderPage = orders.findAll(specification, pageable);
        var receivedTotals = payments.receivedTotalsForOrders(
                orderPage.getContent().stream().map(CustomerOrder::getId).toList());
        return orderPage.map(order -> CustomerOrderSummaryResponse.from(
                order,
                PaymentBalance.from(order.getTotalCop(), receivedTotals.getOrDefault(order.getId(), 0L))));
    }

    @Transactional(readOnly = true)
    public CustomerOrder requireOrder(String orderId) {
        String id = requireUuid(orderId);
        return orders.findById(id).orElseThrow(() -> new OrderNotFoundException(id));
    }

    @Transactional(readOnly = true)
    public CustomerOrderDetailResponse getDetail(String orderId) {
        CustomerOrder order = requireOrder(orderId);
        List<OrderItem> items = orderItems.findAllByOrder_IdOrderByLineNumberAsc(order.getId());
        List<OrderStatusHistory> statusHistory =
                history.findAllByOrder_IdOrderByOccurredAtAsc(order.getId());
        Shipment shipment = shipments.findByOrder_Id(order.getId()).orElse(null);
        PaymentService.OrderPaymentSummary paymentSummary =
                payments.summaryForOrder(order.getId(), order.getTotalCop());
        return CustomerOrderDetailResponse.from(
                order,
                items.stream().map(OrderItemResponse::from).toList(),
                statusHistory.stream().map(OrderStatusHistoryResponse::from).toList(),
                shipment == null ? null : ShipmentResponse.from(shipment),
                paymentSummary.balance(),
                paymentSummary.payments());
    }

    @Transactional(readOnly = true)
    public Page<OrderVariantOptionResponse> listVariantOptions(String search, Pageable pageable) {
        String normalizedSearch = normalizeSearch(search);
        Specification<ProductVariant> specification = (root, query, builder) -> {
            var product = root.join("baseProduct");
            List<jakarta.persistence.criteria.Predicate> predicates = new ArrayList<>();
            predicates.add(builder.isTrue(root.get("active")));
            predicates.add(builder.isTrue(product.get("active")));
            if (normalizedSearch != null) {
                String pattern = "%" + escapeLike(normalizedSearch) + "%";
                predicates.add(builder.or(
                        builder.like(builder.lower(root.get("sku")), pattern, '\\'),
                        builder.like(builder.lower(product.get("name")), pattern, '\\')));
            }
            return builder.and(predicates.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
        return variants.findAll(specification, pageable).map(variant -> {
            InventoryService.InventoryAvailability availability = inventory.availability(variant.getId());
            return OrderVariantOptionResponse.from(
                    variant,
                    availability.physical(),
                    availability.reserved(),
                    availability.available());
        });
    }

    public String confirm(String orderId) {
        String id = requireUuid(orderId);
        return write(() -> {
            lockOrder(id);
            CustomerOrder order = requireOrder(id);
            requireStatus(order, CustomerOrderStatus.RECIBIDO);
            List<OrderItem> items = orderItems.findAllByOrder_IdOrderByLineNumberAsc(id);
            if (items.isEmpty()) throw new OrderRuleViolationException("No se puede confirmar un pedido vacío.");
            Instant now = Instant.now();
            for (OrderItem item : items) {
                requireActiveVariant(item.getVariant());
                inventory.assertReservable(item.getVariant().getId(), item.getQuantity());
            }
            for (OrderItem item : items) {
                reservations.save(new InventoryReservation(item, item.getVariant(), item.getQuantity()));
            }
            reservations.flush();
            shipments.saveAndFlush(new Shipment(order, ShipmentStatus.PENDING));
            transition(order, CustomerOrderStatus.CONFIRMADO, "Pedido confirmado y existencias reservadas", now);
            return id;
        });
    }

    public String cancel(String orderId, String reason) {
        String id = requireUuid(orderId);
        String normalizedReason = requireText(reason, "El motivo de cancelación es obligatorio.");
        return write(() -> {
            lockOrder(id);
            CustomerOrder order = requireOrder(id);
            if (!List.of(
                            CustomerOrderStatus.RECIBIDO,
                            CustomerOrderStatus.CONFIRMADO,
                            CustomerOrderStatus.EN_PREPARACION,
                            CustomerOrderStatus.LISTO_PARA_ENVIO,
                            CustomerOrderStatus.LISTO_PARA_RECOGIDA)
                    .contains(order.getStatus())) {
                throw new OrderRuleViolationException("El pedido no se puede cancelar en su estado actual.");
            }
            if (payments.hasReceivedPayments(id)) {
                throw new OrderRuleViolationException("No se puede cancelar un pedido con pagos recibidos.");
            }
            Instant now = Instant.now();
            for (InventoryReservation reservation : reservations.findAllByOrderItem_Order_Id(id)) {
                if (reservation.getStatus() == ReservationStatus.RESERVED) {
                    reservation.release(now);
                }
            }
            reservations.flush();
            Shipment shipment = shipments.findByOrder_Id(id).orElse(null);
            if (shipment != null) {
                if (shipment.getStatus() != ShipmentStatus.PENDING
                        && shipment.getStatus() != ShipmentStatus.READY_FOR_PICKUP) {
                    throw new OrderRuleViolationException("El envío no permite cancelación en su estado actual.");
                }
                shipment.setStatus(ShipmentStatus.CANCELLED);
                shipments.saveAndFlush(shipment);
            }
            transition(order, CustomerOrderStatus.CANCELADO, normalizedReason, now);
            return id;
        });
    }

    public String startPreparation(String orderId) {
        return transitionOrder(
                orderId, CustomerOrderStatus.CONFIRMADO, CustomerOrderStatus.EN_PREPARACION, null);
    }

    public String markReadyForShipment(String orderId) {
        String id = requireUuid(orderId);
        return write(() -> {
            lockOrder(id);
            CustomerOrder order = requireOrder(id);
            requireStatus(order, CustomerOrderStatus.EN_PREPARACION);
            if (order.getDeliveryMode() != DeliveryMode.HOME) {
                throw new OrderRuleViolationException("El pedido es para recogida, no para envío a domicilio.");
            }
            Shipment shipment = shipments.findByOrder_Id(id)
                    .orElseThrow(() -> new OrderRuleViolationException("El pedido no tiene un envío registrado."));
            if (shipment.getStatus() != ShipmentStatus.PENDING) {
                throw new OrderRuleViolationException("El envío no está pendiente de preparación.");
            }
            transition(order, CustomerOrderStatus.LISTO_PARA_ENVIO, null, Instant.now());
            return id;
        });
    }

    public String markReadyForPickup(String shipmentId) {
        return write(() -> {
            Shipment shipment = lockAndRequireShipment(shipmentId);
            CustomerOrder order = requireOrder(shipment.getOrder().getId());
            requireStatus(order, CustomerOrderStatus.EN_PREPARACION);
            if (order.getDeliveryMode() != DeliveryMode.PICKUP
                    || shipment.getStatus() != ShipmentStatus.PENDING) {
                throw new OrderRuleViolationException("El envío no está listo para habilitar la recogida.");
            }
            shipment.setStatus(ShipmentStatus.READY_FOR_PICKUP);
            shipments.saveAndFlush(shipment);
            transition(order, CustomerOrderStatus.LISTO_PARA_RECOGIDA, null, Instant.now());
            return shipment.getId();
        });
    }

    public String dispatch(String shipmentId, ShipmentDispatchData data) {
        return write(() -> {
            Shipment shipment = lockAndRequireShipment(shipmentId);
            CustomerOrder order = requireOrder(shipment.getOrder().getId());
            requireStatus(order, CustomerOrderStatus.LISTO_PARA_ENVIO);
            if (order.getDeliveryMode() != DeliveryMode.HOME
                    || shipment.getStatus() != ShipmentStatus.PENDING) {
                throw new OrderRuleViolationException("El pedido no está listo para despacharse.");
            }
            List<OrderItem> items = orderItems.findAllByOrder_IdOrderByLineNumberAsc(order.getId());
            Instant now = Instant.now();
            for (OrderItem item : items) {
                InventoryReservation reservation = reservations.findByOrderItem_Id(item.getId())
                        .orElseThrow(() -> new OrderRuleViolationException(
                                "El pedido no tiene una reserva para todas sus líneas."));
                reservation.consume(now);
                reservations.saveAndFlush(reservation);
                inventory.recordSaleMovement(
                        item.getVariant().getId(),
                        item.getQuantity(),
                        order.getId(),
                        "Despacho de pedido " + order.getOrderNumber());
            }
            shipment.setStatus(ShipmentStatus.IN_TRANSIT);
            shipment.setCarrierName(normalizeOptional(data == null ? null : data.carrierName()));
            shipment.setTrackingNumber(normalizeOptional(data == null ? null : data.trackingNumber()));
            shipment.setShippedAt(now);
            appendNote(shipment, data == null ? null : data.notes());
            shipments.saveAndFlush(shipment);
            transition(order, CustomerOrderStatus.ENVIADO, null, now);
            return shipment.getId();
        });
    }

    public String deliver(String shipmentId) {
        return write(() -> {
            Shipment shipment = lockAndRequireShipment(shipmentId);
            CustomerOrder order = requireOrder(shipment.getOrder().getId());
            requireStatus(order, CustomerOrderStatus.ENVIADO);
            if (order.getDeliveryMode() != DeliveryMode.HOME
                    || shipment.getStatus() != ShipmentStatus.IN_TRANSIT) {
                throw new OrderRuleViolationException("El envío no puede marcarse como entregado.");
            }
            Instant now = Instant.now();
            shipment.setStatus(ShipmentStatus.DELIVERED);
            shipment.setDeliveredAt(now);
            shipments.saveAndFlush(shipment);
            transition(order, CustomerOrderStatus.ENTREGADO, null, now);
            return shipment.getId();
        });
    }

    public String pickUp(String shipmentId, String pickedUpBy) {
        String receiver = requireText(pickedUpBy, "Indica quién recibió el pedido.");
        if (receiver.length() > 160) throw new InvalidOrderDataException("El nombre no puede superar 160 caracteres.");
        return write(() -> {
            Shipment shipment = lockAndRequireShipment(shipmentId);
            CustomerOrder order = requireOrder(shipment.getOrder().getId());
            requireStatus(order, CustomerOrderStatus.LISTO_PARA_RECOGIDA);
            if (order.getDeliveryMode() != DeliveryMode.PICKUP
                    || shipment.getStatus() != ShipmentStatus.READY_FOR_PICKUP) {
                throw new OrderRuleViolationException("El pedido no está disponible para recogida.");
            }
            Instant now = Instant.now();
            shipment.setStatus(ShipmentStatus.PICKED_UP);
            shipment.setPickedUpBy(receiver);
            shipment.setDeliveredAt(now);
            shipments.saveAndFlush(shipment);
            transition(order, CustomerOrderStatus.ENTREGADO, null, now);
            return shipment.getId();
        });
    }

    public String reportIncident(String shipmentId, String reason) {
        String description = requireText(reason, "Describe la novedad del envío.");
        return updateIncident(shipmentId, description, ShipmentStatus.INCIDENT);
    }

    public String resumeAfterIncident(String shipmentId) {
        return updateIncident(shipmentId, null, ShipmentStatus.IN_TRANSIT);
    }

    @Transactional(readOnly = true)
    public ShipmentResponse requireShipment(String shipmentId) {
        String id = requireUuid(shipmentId);
        Shipment shipment = shipments.findById(id).orElseThrow(() -> new ShipmentNotFoundException(id));
        return ShipmentResponse.from(shipment);
    }

    private String transitionOrder(
            String orderId, CustomerOrderStatus expected, CustomerOrderStatus target, String reason) {
        String id = requireUuid(orderId);
        return write(() -> {
            lockOrder(id);
            CustomerOrder order = requireOrder(id);
            requireStatus(order, expected);
            transition(order, target, reason, Instant.now());
            return id;
        });
    }

    private String updateIncident(String shipmentId, String reason, ShipmentStatus target) {
        return write(() -> {
            Shipment shipment = lockAndRequireShipment(shipmentId);
            CustomerOrder order = requireOrder(shipment.getOrder().getId());
            requireStatus(order, CustomerOrderStatus.ENVIADO);
            if (order.getDeliveryMode() != DeliveryMode.HOME) {
                throw new OrderRuleViolationException("Las recogidas no tienen incidencias de transporte.");
            }
            if (target == ShipmentStatus.INCIDENT
                    && shipment.getStatus() != ShipmentStatus.IN_TRANSIT) {
                throw new OrderRuleViolationException("Solo se puede reportar una novedad durante el transporte.");
            }
            if (target == ShipmentStatus.IN_TRANSIT
                    && shipment.getStatus() != ShipmentStatus.INCIDENT) {
                throw new OrderRuleViolationException("El envío no tiene una novedad pendiente.");
            }
            shipment.setStatus(target);
            if (reason != null) appendNote(shipment, reason);
            shipments.saveAndFlush(shipment);
            return shipment.getId();
        });
    }

    private OrderContent buildContent(OrderData data) {
        if (data == null) throw new InvalidOrderDataException("Los datos del pedido son obligatorios.");
        OrderChannel channel = enumValue(OrderChannel.class, data.channel(), "El canal del pedido no es válido.");
        DeliveryMode deliveryMode =
                enumValue(DeliveryMode.class, data.deliveryMode(), "El modo de entrega no es válido.");
        if (data.shippingCop() == null || data.shippingCop() < 0) {
            throw new InvalidOrderDataException("El costo de envío debe ser cero o mayor.");
        }
        Customer customer = null;
        String buyerName;
        String buyerPhone;
        if (data.customerId() != null && !data.customerId().isBlank()) {
            String customerId = requireUuid(data.customerId());
            customer = customers.findById(customerId)
                    .orElseThrow(() -> new InvalidOrderDataException("El cliente indicado no existe."));
            if (!customer.isActive()) throw new OrderRuleViolationException("El cliente está inactivo.");
            if (hasText(data.buyerName()) || hasText(data.buyerPhone())) {
                throw new InvalidOrderDataException(
                        "No envíes datos de cliente ocasional junto con un cliente registrado.");
            }
            buyerName = customer.getName();
            buyerPhone = customer.getPhoneDisplay();
        } else {
            buyerName = normalizeRequired(data.buyerName(), "El nombre del cliente ocasional es obligatorio.");
            buyerPhone = normalizeOptional(data.buyerPhone());
        }
        if (buyerName.length() > 160) throw new InvalidOrderDataException("El nombre no puede superar 160 caracteres.");
        if (buyerPhone != null && buyerPhone.length() > 40) {
            throw new InvalidOrderDataException("El teléfono no puede superar 40 caracteres.");
        }

        String recipientName = normalizeOptional(data.recipientName());
        String recipientPhone = normalizeOptional(data.recipientPhone());
        String address = normalizeOptional(data.deliveryAddress());
        String deliveryCity = normalizeOptional(data.deliveryCity());
        String deliveryNeighborhood = normalizeOptional(data.deliveryNeighborhood());
        if (customer != null && deliveryMode == DeliveryMode.HOME) {
            if (recipientName == null) recipientName = customer.getName();
            if (address == null) address = normalizeOptional(customer.getAddress());
            if (deliveryCity == null) deliveryCity = normalizeOptional(customer.getCity());
            if (deliveryNeighborhood == null) deliveryNeighborhood = normalizeOptional(customer.getNeighborhood());
        }
        if (deliveryMode == DeliveryMode.HOME) {
            if (recipientName == null) {
                throw new InvalidOrderDataException("El nombre de quien recibe es obligatorio para el envío.");
            }
            if (address == null) throw new InvalidOrderDataException("La dirección de entrega es obligatoria.");
            if (recipientName.length() > 160 || (recipientPhone != null && recipientPhone.length() > 40)
                    || address.length() > 1000) {
                throw new InvalidOrderDataException("Los datos de entrega exceden la longitud permitida.");
            }
        } else {
            if (data.shippingCop() != 0) {
                throw new InvalidOrderDataException("La recogida en tienda no admite costo de envío.");
            }
            if (recipientName != null || recipientPhone != null || address != null) {
                throw new InvalidOrderDataException("La recogida en tienda no requiere datos de envío.");
            }
            if (deliveryCity != null || deliveryNeighborhood != null) {
                throw new InvalidOrderDataException("La recogida en tienda no requiere datos de ubicación.");
            }
        }
        String notes = normalizeOptional(data.notes());
        if (notes != null && notes.length() > 4000) {
            throw new InvalidOrderDataException("Las notas no pueden superar 4000 caracteres.");
        }
        if (data.items() == null || data.items().isEmpty()) {
            throw new InvalidOrderDataException("El pedido debe incluir al menos un producto.");
        }

        List<OrderLineContent> lines = new ArrayList<>();
        java.util.HashSet<String> seenVariantIds = new java.util.HashSet<>();
        long subtotal = 0;
        try {
            for (OrderLineData line : data.items()) {
                if (line == null || line.quantity() == null || line.quantity() <= 0) {
                    throw new InvalidOrderDataException("Cada cantidad debe ser un entero mayor que cero.");
                }
                String variantId = requireUuid(line.variantId());
                if (!seenVariantIds.add(variantId)) {
                    throw new InvalidOrderDataException("No repitas una variante en el mismo pedido.");
                }
                ProductVariant variant = variants.findById(variantId)
                        .orElseThrow(() -> new InvalidOrderDataException("Una variante del pedido no existe."));
                requireActiveVariant(variant);
                Long unitPrice = variant.getPriceCop();
                if (unitPrice == null || unitPrice < 0) {
                    throw new OrderRuleViolationException("La variante no tiene un precio válido.");
                }
                long lineTotal = Math.multiplyExact(unitPrice, (long) line.quantity());
                subtotal = Math.addExact(subtotal, lineTotal);
                lines.add(new OrderLineContent(
                        variant,
                        lines.size() + 1,
                        variant.getBaseProduct().getName(),
                        variant.getSku(),
                        variant.getPresentationGrams(),
                        variant.getGrindMode(),
                        line.quantity(),
                        unitPrice,
                        lineTotal));
            }
            return new OrderContent(
                    customer,
                    buyerName,
                    buyerPhone,
                    channel,
                    deliveryMode,
                    subtotal,
                    data.shippingCop(),
                    Math.addExact(subtotal, data.shippingCop()),
                    deliveryMode == DeliveryMode.HOME ? recipientName : null,
                    deliveryMode == DeliveryMode.HOME ? recipientPhone : null,
                    deliveryMode == DeliveryMode.HOME ? address : null,
                    deliveryMode == DeliveryMode.HOME ? deliveryCity : null,
                    deliveryMode == DeliveryMode.HOME ? deliveryNeighborhood : null,
                    notes,
                    lines);
        } catch (ArithmeticException exception) {
            throw new InvalidOrderDataException("El total del pedido excede el valor admitido.");
        }
    }

    private void saveItems(CustomerOrder order, List<OrderLineContent> lines) {
        for (OrderLineContent line : lines) {
            orderItems.save(new OrderItem(
                    order,
                    line.variant(),
                    line.lineNumber(),
                    line.productName(),
                    line.sku(),
                    line.presentationGrams(),
                    line.grindMode(),
                    line.quantity(),
                    line.unitPrice(),
                    line.lineTotal()));
        }
        orderItems.flush();
    }

    private void requireActiveVariant(ProductVariant variant) {
        if (!variant.isActive() || !variant.getBaseProduct().isActive()) {
            throw new OrderRuleViolationException("Todos los productos y variantes del pedido deben estar activos.");
        }
    }

    private void transition(
            CustomerOrder order, CustomerOrderStatus target, String reason, Instant at) {
        CustomerOrderStatus previous = order.getStatus();
        order.setStatus(target);
        orders.saveAndFlush(order);
        history.saveAndFlush(new OrderStatusHistory(order, previous, target, at, reason, "USER"));
    }

    private void requireStatus(CustomerOrder order, CustomerOrderStatus expected) {
        if (order.getStatus() != expected) {
            throw new OrderRuleViolationException(
                    "La operación no está permitida para pedidos en estado " + order.getStatus() + ".");
        }
    }

    private Shipment lockAndRequireShipment(String shipmentId) {
        String id = requireUuid(shipmentId);
        int locked = jdbc.update(
                "UPDATE customer_order SET updated_at = updated_at "
                        + "WHERE id = (SELECT order_id FROM shipment WHERE id = ?)",
                id);
        if (locked == 0) throw new ShipmentNotFoundException(id);
        return shipments.findById(id).orElseThrow(() -> new ShipmentNotFoundException(id));
    }

    private void lockOrder(String orderId) {
        if (jdbc.update(
                "UPDATE customer_order SET updated_at = updated_at WHERE id = ?", orderId) == 0) {
            throw new OrderNotFoundException(orderId);
        }
    }

    private String write(Supplier<String> action) {
        RuntimeException lastBusy = null;
        for (int attempt = 0; attempt < WRITE_RETRIES; attempt++) {
            try {
                String result = writeTransaction.execute(status -> action.get());
                return Objects.requireNonNull(result);
            } catch (RuntimeException exception) {
                if (!isSqliteBusy(exception)) throw exception;
                lastBusy = exception;
                if (attempt + 1 < WRITE_RETRIES) {
                    try {
                        Thread.sleep(25L << attempt);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException("Se interrumpió la espera por bloqueo de SQLite.", interrupted);
                    }
                }
            }
        }
        throw Objects.requireNonNull(lastBusy);
    }

    private boolean isSqliteBusy(Throwable exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sqlException
                    && (sqlException.getErrorCode() == 5 || sqlException.getErrorCode() == 6)) {
                return true;
            }
            if (cause instanceof DataAccessException
                    && cause.getMessage() != null
                    && (cause.getMessage().contains("SQLITE_BUSY")
                            || cause.getMessage().contains("SQLITE_LOCKED"))) {
                return true;
            }
        }
        return false;
    }

    private static String normalizeSearch(String value) {
        if (value == null || value.isBlank()) return null;
        String normalized = Normalizer.normalize(value.strip(), Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        if (normalized.length() > MAX_SEARCH_LENGTH) {
            throw new InvalidOrderDataException("La búsqueda no puede superar " + MAX_SEARCH_LENGTH + " caracteres.");
        }
        return normalized;
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static String normalizeRequired(String value, String message) {
        String normalized = normalizeOptional(value);
        if (normalized == null) throw new InvalidOrderDataException(message);
        return normalized;
    }

    private static String requireText(String value, String message) {
        return normalizeRequired(value, message);
    }

    private static String normalizeOptional(String value) {
        if (value == null || value.isBlank()) return null;
        return Normalizer.normalize(value.strip(), Normalizer.Form.NFKC);
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static <T extends Enum<T>> T enumValue(Class<T> type, String value, String message) {
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw new InvalidOrderDataException(message);
        }
    }

    private static String requireUuid(String value) {
        if (value == null) throw new InvalidOrderDataException("El identificador UUID es obligatorio.");
        try {
            String canonical = UUID.fromString(value).toString();
            if (!canonical.equals(value)) throw new IllegalArgumentException("UUID no canónico");
            return canonical;
        } catch (IllegalArgumentException exception) {
            throw new InvalidOrderDataException("El identificador debe ser un UUID canónico de 36 caracteres.");
        }
    }

    private static String newOrderNumber() {
        return "RS-" + UUID.randomUUID().toString().replace("-", "").substring(0, 27);
    }

    private static void appendNote(Shipment shipment, String addition) {
        String normalized = normalizeOptional(addition);
        if (normalized == null) return;
        String current = shipment.getNotes();
        String combined = current == null || current.isBlank() ? normalized : current + "\n" + normalized;
        if (combined.length() > 4000) {
            throw new InvalidOrderDataException("Las notas del envío no pueden superar 4000 caracteres.");
        }
        shipment.setNotes(combined);
    }

    public record OrderData(
            String customerId,
            String buyerName,
            String buyerPhone,
            String channel,
            String deliveryMode,
            Long shippingCop,
            String recipientName,
            String recipientPhone,
            String deliveryAddress,
            String deliveryCity,
            String deliveryNeighborhood,
            String notes,
            List<OrderLineData> items) {
        public OrderData(
                String customerId,
                String buyerName,
                String buyerPhone,
                String channel,
                String deliveryMode,
                Long shippingCop,
                String recipientName,
                String recipientPhone,
                String deliveryAddress,
                String notes,
                List<OrderLineData> items) {
            this(customerId, buyerName, buyerPhone, channel, deliveryMode, shippingCop,
                    recipientName, recipientPhone, deliveryAddress, null, null, notes, items);
        }
    }

    public record OrderLineData(String variantId, Integer quantity) {
    }

    public record ShipmentDispatchData(String carrierName, String trackingNumber, String notes) {
    }

    private record OrderContent(
            Customer customer,
            String buyerName,
            String buyerPhone,
            OrderChannel channel,
            DeliveryMode deliveryMode,
            long subtotal,
            long shipping,
            long total,
            String recipientName,
            String recipientPhone,
            String deliveryAddress,
            String deliveryCity,
            String deliveryNeighborhood,
            String notes,
            List<OrderLineContent> lines) {
    }

    private record OrderLineContent(
            ProductVariant variant,
            int lineNumber,
            String productName,
            String sku,
            int presentationGrams,
            GrindMode grindMode,
            int quantity,
            Long unitPrice,
            long lineTotal) {
    }
}
