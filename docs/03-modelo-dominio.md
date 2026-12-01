# Modelo de dominio y persistencia propuesta

## Convenciones

- La base es SQLite local y Flyway controla el esquema. Este documento es diseño, no migración: no cambia la Prueba 1.
- IDs: UUID canónico lowercase de 36 caracteres guardado como `VARCHAR(36)` en SQLite y `String` en Java; generado en aplicación con `UUID.randomUUID().toString()`. Todas las FK usan exactamente el mismo tipo/texto. Esta recomendación sigue el tipo realmente probado en la Prueba 1; no se usa Long para IDs funcionales.
- Fechas-hora: Java `Instant` como epoch-millis SQLite `INTEGER` UTC; mostrar en `America/Bogota`. Fechas comerciales sin hora como `LocalDate` ISO `TEXT` (`YYYY-MM-DD`).
- Importes: pesos colombianos enteros; SQLite `INTEGER`, Java `Long`. Sin `REAL`, `float` ni decimales monetarios. Cantidades de productos: `INTEGER` positivo.
- Estados y SKU normalizados; FK a registros históricos con `RESTRICT`/`NO ACTION`; catálogo se desactiva y nunca se borra si tiene historia.
- Tablas operativas incluyen `created_at`, `updated_at` cuando corresponda; eventos incluyen `occurred_at` y razón/notas.

## Entidades y atributos

Los nombres de columna son orientativos. Todas las tablas funcionales usan UUID de texto como PK/FK, incluyendo StoreProfile y BackupHistory. La fila singleton de StoreProfile se asegura con una columna `singleton_key=1 UNIQUE`, no con otro tipo de identificador.

| Entidad | Campos principales y tipos |
|---|---|
| **ProductCategory** | `id UUID-text`, `name String(100)`, `name_key String(100) UNIQUE`, `description String NULL`, `active Boolean`, timestamps. Todo ProductBase pertenece obligatoriamente a una categoría. `name_key` se calcula quitando espacios externos, aplicando NFKC, colapsando espacios Unicode consecutivos y convirtiendo a minúsculas con `Locale.ROOT`; así no depende del locale del sistema. |
| **ProductBase** *(antes Product)* | `id UUID-text`, `name String(160)`, `description String`, `origin String NULL`, `region String NULL`, `variety String NULL`, `process String NULL`, `flavor_notes String NULL`, `roast_profile String NULL`, `category_id UUID-text NOT NULL FK`, `active Boolean`, timestamps. Describe el café; no tiene precio ni existencias propias. |
| **ProductVariant** | `id UUID-text`, `base_product_id UUID-text FK`, `sku String(40) UNIQUE`, `presentation_grams Integer CHECK >0`, `grind_mode Enum(GROUND/WHOLE_BEAN)`, `price_cop Long CHECK >=0`, `minimum_stock Integer CHECK >=0`, `active Boolean`, timestamps. Solo se crean combinaciones realmente vendidas. Se desactiva con `active=false`; V3 impide borrarla físicamente y las futuras FK desde pedidos, ventas o movimientos deberán usar `RESTRICT`/`NO ACTION`. |
| **ProductImage** *(adicional)* | `id UUID-text`, `base_product_id UUID-text FK`, `relative_path String(1000)`, `original_name String(255) NULL`, `mime_type String(127) NOT NULL`, `is_primary Boolean`, `display_order Integer CHECK >=0`, `created_at`. No almacena el archivo ni un hash en esta etapa; la ruta es relativa y rechaza rutas absolutas y segmentos `.`/`..` tanto con `/` como con `\\`. Los archivos físicos se guardarán localmente bajo el directorio de datos de la aplicación; su gestión se implementará en el módulo de imágenes. |
| **Inventory** | `id UUID-text`, `variant_id UUID-text UNIQUE FK`, `quantity_on_hand Integer CHECK >=0`, `updated_at`. No almacena `quantity_reserved`; available se deriva de reservas activas. Se crea junto con cada variante. |
| **InventoryMovement** | `id UUID-text`, `variant_id UUID-text FK`, `type Enum`, `quantity Integer CHECK >0`, `occurred_at`, `reason String`, `notes String NULL`, `reference_type String NULL`, `reference_id UUID-text NULL`, `balance_after Integer CHECK >=0`, `created_at`. Cantidad siempre positiva; tipo decide dirección. |
| **Customer** | `id UUID-text`, `name String(160)`, `phone_normalized String(30)`, `phone_display String(40)`, `email String(254) NULL`, `notes String NULL`, `active Boolean`, timestamps. Teléfono indexado, no único. |
| **CustomerOrder** | `id UUID-text`, `order_number String(30) UNIQUE`, `customer_id UUID-text NULL FK`, `buyer_name_snapshot String(160)`, `buyer_phone_snapshot String(40) NULL`, `status Enum`, `channel Enum(WHATSAPP/PRESENCIAL)`, `delivery_mode Enum(HOME/PICKUP)`, `placed_at`, `subtotal_cop Long`, `shipping_cop Long`, `total_cop Long`, datos de destinatario/dirección snapshot NULL para pickup, `notes`, timestamps, `version Integer`. `channel` solo identifica el origen del pedido; no integra WhatsApp. `subtotal_cop` es la suma de las líneas; `total_cop = subtotal_cop + shipping_cop`. Importes no negativos.
| **OrderItem** | `id UUID-text`, `order_id UUID-text FK`, `variant_id UUID-text FK`, `line_number Integer`, snapshots de base/SKU/presentación gramos/molienda, `quantity Integer CHECK >0` (paquetes), `unit_price_cop Long`, `line_total_cop Long`, timestamps. Precio y presentación quedan congelados. `line_total_cop = quantity * unit_price_cop`; no hay descuentos en el MVP. |
| **InventoryReservation** | `id UUID-text`, `order_item_id UUID-text FK UNIQUE NOT NULL`, `variant_id UUID-text FK`, `quantity Integer CHECK >0`, `status Enum(RESERVED/RELEASED/CONSUMED)`, `reserved_at`, `released_at NULL`, `consumed_at NULL`. Detalle fuente de verdad para cantidades reservadas. Nace en `RESERVED`; solo puede pasar a `RELEASED` o `CONSUMED`, y una reserva `RELEASED` no se reactiva. La unicidad de `order_item_id` impide reservas duplicadas por línea. |
| **OrderStatusHistory** | `id UUID-text`, `order_id UUID-text FK`, `from_status Enum NULL`, `to_status Enum`, `occurred_at`, `reason String NULL`, `source String`. Append-only y en la misma transacción que la transición. |
| **Payment** | `id UUID-text`, `order_id UUID-text FK`, `method Enum(CASH/TRANSFER/NEQUI/OTHER)`, `method_label String NULL` (obligatoria si method=OTHER; etiqueta personalizada del pago), `amount_received_cop Long CHECK >0`, `balance_after_cop Long NULL CHECK >=0` (saldo inmutable capturado al registrar el pago), `received_at`, `reference String NULL`, `notes String NULL`, `status Enum(RECEIVED/VOIDED)`, `void_reason String NULL`, `voided_at Instant NULL`, `created_at`, `version Integer`. `RECEIVED` representa dinero realmente recibido. `VOIDED` solo corrige con auditoría y motivo un registro ingresado por error que no representa dinero recibido; nunca representa un reembolso ni permite anular dinero que sí se recibió. `balance_after_cop` es NULL únicamente para registros anteriores a V10; no se reconstruye a partir del saldo actual del pedido. |
| **Shipment** | `id UUID-text`, `order_id UUID-text UNIQUE FK NOT NULL`, `status Enum(PENDING/IN_TRANSIT/DELIVERED/INCIDENT/READY_FOR_PICKUP/PICKED_UP/CANCELLED)`, `carrier_name String NULL`, `tracking_number String NULL`, `shipped_at NULL`, `delivered_at NULL`, `picked_up_by String NULL`, `notes String NULL`, timestamps. Como máximo uno por CustomerOrder. Se crea al confirmar el pedido, dentro de la misma transacción que confirma y reserva inventario; modalidad se toma de CustomerOrder y pickup no exige dirección/transportadora. |
| **StoreProfile** | `id UUID-text`, `singleton_key Integer UNIQUE CHECK=1`, `commercial_name String(160)`, `logo_relative_path String NULL`, teléfono/WhatsApp, dirección, ciudad/departamento, datos de comprobantes, `currency_code='COP'`, `timezone='America/Bogota'`, `date_format` y `updated_at`. Una fila; el logo se conserva como archivo bajo el directorio persistente de datos de la aplicación. |
| **BackupHistory** | `id UUID-text`, `operation Enum(LOCAL/EXPORT/RESTORE)`, `trigger_type Enum(AUTOMATIC/MANUAL)`, `status Enum`, `path String`, `encrypted Boolean`, `checksum String NULL`, `schema_version String`, `started_at`, `completed_at NULL`, `error_summary String NULL`. `trigger_type` es independiente de `operation`. Sin FK a StoreProfile ni a otra entidad de negocio; nunca almacena contraseña. |

## Relaciones y cardinalidades

```mermaid
erDiagram
    PRODUCT_CATEGORY o|--o{ PRODUCT_BASE : clasifica
    PRODUCT_BASE ||--|{ PRODUCT_VARIANT : ofrece
    PRODUCT_BASE ||--o{ PRODUCT_IMAGE : ilustra
    PRODUCT_VARIANT ||--|| INVENTORY : tiene
    PRODUCT_VARIANT ||--o{ INVENTORY_MOVEMENT : registra
    PRODUCT_VARIANT ||--o{ ORDER_ITEM : aparece_en
    CUSTOMER o|--o{ CUSTOMER_ORDER : realiza
    CUSTOMER_ORDER ||--|{ ORDER_ITEM : contiene
    CUSTOMER_ORDER ||--o{ ORDER_STATUS_HISTORY : historial
    ORDER_ITEM ||--o| INVENTORY_RESERVATION : reserva
    PRODUCT_VARIANT ||--o{ INVENTORY_RESERVATION : reservado_de
    CUSTOMER_ORDER ||--o{ PAYMENT : recibe
    CUSTOMER_ORDER ||--o| SHIPMENT : cumplimiento
```

`STORE_PROFILE` y `BACKUP_HISTORY` son entidades independientes del grafo anterior. BackupHistory describe operaciones locales y no se relaciona artificialmente con el perfil de tienda. En el MVP, Ranik Store no mantiene credenciales, PIN, configuración de acceso local ni bloqueo por inactividad; el propietario protege el acceso al equipo con su cuenta Windows. No existe una entidad `LocalAccessSettings`. No se crea `CustomerAddress`: CustomerOrder conserva su propia copia de dirección y destinatario. `customer_id` en CustomerOrder es opcional para ventas ocasionales; los snapshots del comprador conservan la información necesaria.

El cambio de imagen principal se implementará más adelante en una única transacción: primero se desmarca la imagen principal actual y luego se marca la nueva, respetando el índice único parcial para que nunca queden dos imágenes principales simultáneamente.

La retención automática conserva las últimas siete copias con estado exitoso. La política no elimina copias manuales, independientemente de su antigüedad o cantidad.

## Inventario e integridad

Tipos de movimiento y efecto sobre `quantity_on_hand`:

| Tipo | Efecto | Ejemplo |
|---|---:|---|
| `RECEIPT` | `+quantity` | Entrada inicial o compra recibida manualmente. |
| `ADJUSTMENT_IN` | `+quantity` | Conteo encontró sobrante; exige razón. |
| `SALE_OUT` | `-quantity` | Despacho confirmado del pedido. |
| `ADJUSTMENT_OUT` | `-quantity` | Conteo encontró faltante; exige razón. |
| `DAMAGE_OUT` | `-quantity` | Daño, pérdida o baja; exige razón. |

No hay movimientos de cero. Las reservas no alteran existencia física ni generan movimiento. La fuente de verdad para lo reservado son las filas `InventoryReservation` en estado `RESERVED`; disponible = `Inventory.quantity_on_hand - SUM(reservas RESERVED de la variante)`. Al confirmar el pedido se crean las reservas para todas las líneas y se valida disponibilidad en una transacción; una línea solo puede tener una reserva y, si falta stock en cualquiera, se revierte toda la confirmación. Una reserva nace `RESERVED` y solo puede pasar una vez a `RELEASED` o `CONSUMED`; `RELEASED` no se reactiva. Al cancelar se liberan todas las reservas aplicables en una única transacción junto con la cancelación del pedido. Al despachar se consumen todas las reservas, se disminuye existencia, se registra `SALE_OUT` y se avanza el pedido en una única transacción. Condiciones de estado/índices únicos impiden doble consumo. Se maneja `SQLITE_BUSY` reintentando la transacción completa con límite y recalculando disponibilidad. No se mantiene un segundo contador `quantity_reserved` que pueda divergir del detalle. `RETURN_IN` queda fuera del MVP y se evaluará junto con el futuro flujo de devoluciones.

## Pagos del MVP

- `Payment` representa exclusivamente dinero recibido de verdad; no representa promesa de pago. Se permiten uno o varios pagos parciales por pedido.
- El saldo se calcula como `saldo_pendiente = total_pedido - SUM(pagos_recibidos)`. La suma solo incluye registros `RECEIVED`; los registros anulados por error con razón no cuentan como recaudo.
- Cada pago nuevo se valida en una transacción para impedir que el total de pagos recibidos supere el total del pedido. Pago completo corresponde a saldo cero; parcial a suma mayor que cero y menor que el total; sin pago a suma cero.
- Estados derivados: `SIN_PAGO` si suma recibida = 0 y total > 0; `PARCIAL` si suma recibida está entre 0 y total; `PAGADO` si suma recibida = total. Un pedido de total cero es `PAGADO`.
- Contraentrega es una modalidad de cobro; se crea el Payment cuando el dinero se recibe, incluso después de la entrega. Se permite despachar o entregar con saldo pendiente.
- `VOIDED` no representa dinero efectivamente recibido y solo corrige un registro ingresado por error que no correspondía a dinero real; se conserva la fila, motivo y fecha de anulación para auditoría. Si el dinero sí se recibió, no se puede cambiar el pago a `VOIDED` para simular que nunca existió. Si el pedido se registró por error pero existe dinero real recibido, requiere resolución administrativa fuera del flujo ordinario del MVP. No se crean créditos ni entidades de reembolso para ese caso.
- Si un pedido tiene al menos un Payment vigente en estado `RECEIVED`, no se permite cancelarlo en el MVP, porque el sistema no puede registrar reembolsos. Las excepciones deben resolverse fuera del sistema y no alterar silenciosamente el historial.
- Desde V10, al registrar un pago la transacción captura `balance_after_cop = saldo pendiente vigente - importe recibido`; el valor no cambia si después se modifica el pedido o se anula el registro erróneo. Pagos anteriores a V10 conservan NULL, sin backfill.

## Comprobantes PDF

Los comprobantes comerciales de pedido, pago y entrega se generan bajo demanda y no se persisten como entidades. Se construyen con snapshots de OrderItem, CustomerOrder y Payment, sin consultar precios actuales del catálogo. El comprobante de pago muestra su `balance_after_cop`; para pagos anteriores a V10 informa que ese saldo no está disponible en vez de inferirlo desde el estado actual. No son facturas electrónicas ni documentos fiscales.

## Devoluciones, reembolsos y promociones — FUERA DEL MVP / FASE FUTURA

No forman parte del esquema MVP las entidades `SalesReturn`, `SalesReturnItem`, `PaymentRefund`, `Promotion` ni `PromotionContact`; tampoco habrá ajustes del saldo por devolución, descuentos, códigos promocionales, compensaciones ni movimientos `RETURN_IN`. No se incorporan relaciones, estados, acumuladores o endpoints para estos procesos. En una fase futura deberán diseñarse conjuntamente y probarse con pagos históricos antes de habilitarse.

## Estados y transiciones

### Pedido

Envío: `RECIBIDO -> CONFIRMADO -> EN_PREPARACION -> LISTO_PARA_ENVIO -> ENVIADO -> ENTREGADO`. Recogida: `RECIBIDO -> CONFIRMADO -> EN_PREPARACION -> LISTO_PARA_RECOGIDA -> ENTREGADO` (la recogida queda confirmada en Shipment). Antes de que exista un Payment vigente en estado `RECEIVED`, desde RECIBIDO, CONFIRMADO o EN_PREPARACION se puede cancelar con motivo; si hay reserva se libera en la misma transacción. `LISTO_PARA_ENVIO` puede cancelarse mientras no se marcó ENVIADO, y una recogida hasta confirmarla. Si existe un pago recibido vigente, el pedido no se cancela en el MVP por no existir reembolso en el sistema. ENVIADO no admite cancelación ordinaria. ENTREGADO no se cancela ni reabre. Toda transición registra OrderStatusHistory.

### Reserva y envío

Reserva: `RESERVED -> RELEASED` por cancelación previa al despacho, o `RESERVED -> CONSUMED` al despacho; no hay reactivación. Shipment se crea `PENDING` junto con la transición de CustomerOrder a `CONFIRMADO`, y su `order_id` único garantiza como máximo uno por pedido. Domicilio: `PENDING -> IN_TRANSIT -> DELIVERED`; `IN_TRANSIT` puede pasar temporalmente a `INCIDENT` y volver a `IN_TRANSIT`. Recogida: `PENDING -> READY_FOR_PICKUP -> PICKED_UP`. Si se cancela el pedido antes de despacho/recogida, Shipment pasa a `CANCELLED` dentro de la misma transacción que cancela el pedido y libera reservas. El despacho actualiza Shipment a `IN_TRANSIT` y CustomerOrder a `ENVIADO` en una transacción; la entrega actualiza Shipment a `DELIVERED` y CustomerOrder a `ENTREGADO` en una transacción. En recogida, `READY_FOR_PICKUP` se registra junto con CustomerOrder `LISTO_PARA_RECOGIDA`, y `PICKED_UP` junto con CustomerOrder `ENTREGADO`, cada par atómicamente. La entrega/recogida no exige que el pedido esté pagado. Quién recibe/recoge y la fecha/hora son históricos.

### Producto, cliente y pago

ProductBase/ProductVariant/Customer usan `active`; desactivar impide nuevos usos pero conserva referencias. Payment puede pasar de `RECEIVED` a `VOIDED` solo para corregir un registro erróneo y con razón; no se borran eventos. No existe ciclo de devolución o reembolso en el MVP.

## Índices y restricciones

- Únicos: UUID PK; `(order_id, line_number)` en OrderItem; `ProductVariant.sku`, `CustomerOrder.order_number`, `Shipment.order_id`, `Inventory.variant_id`, `InventoryReservation.order_item_id`, `ProductCategory.name`, `StoreProfile.singleton_key`.
- Búsqueda/consulta: `Customer.phone_normalized/name`, `ProductBase.name/origin/region/variety/process`, `ProductVariant.active/presentation_grams/grind_mode/sku`, `CustomerOrder.status/placed_at`, `CustomerOrder.customer_id/placed_at`, `CustomerOrder.delivery_mode`, `Payment.order_id/received_at`, `InventoryMovement.variant_id/occurred_at`, `InventoryReservation.variant_id/status`, `OrderStatusHistory.order_id/occurred_at`, `Shipment.status`.
- CHECKs de UUID-longitud/formato cuando se pueda, importes y cantidades no negativos/positivos, total del pedido y relación de tipo de entrega. FK activas y eliminación restrictiva para historia. La suma de OrderItem para validar `subtotal_cop`, `total_cop = subtotal_cop + shipping_cop`, y la suma acumulada de Payments `RECEIVED` para impedir sobrepasar `total_cop` son reglas que involucran varias filas y se validan transaccionalmente; no se pueden garantizar con un CHECK de una sola fila. Una corrección/anulación de pago conserva la fila, motivo y `voided_at`; pagos con dinero realmente recibido no se anulan.
- Listados grandes usan paginación y filtros con índices; no cargar todos los movimientos o clientes en memoria.

## Conservación histórica

Nombre del producto base, SKU de variante, gramos, molienda, precio y cantidad se copian a OrderItem; comprador/destinatario/contacto/dirección se copian a CustomerOrder. Cambios posteriores de catálogo o cliente no reescriben pedidos. Los archivos de imagen se guardan localmente y se incluyen en backups. Bases, variantes y clientes se desactivan; pedidos, pagos, movimientos e historiales se conservan. Correcciones de pagos ingresados por error usan anulación con razón. No se guardan conversaciones WhatsApp.

