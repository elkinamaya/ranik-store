# Alcance del MVP, decisiones aprobadas e implementación

## Objetivo

Entregar una aplicación local para un vendedor/administrador de tienda que registra manualmente catálogo de café y variantes, inventario, clientes registrados u ocasionales, pedidos, pagos y entregas; consulta el negocio y protege base y archivos locales con copias recuperables. Opera offline y no automatiza canales externos.

## Incluido en el MVP

1. **Acceso local:** acceso directo a Ranik Store bajo la sesión de la única cuenta Windows del propietario; el MVP no implementa autenticación ni bloqueo propios.
2. **Catálogo:** productos base (origen, región, variedad, proceso, notas/perfil de tueste, descripción e imágenes locales) y variantes comerciales con SKU, gramos de presentación, molienda, precio, stock y stock mínimo propios.
3. **Inventario:** movimientos trazables y reservas por variantes; agotado si disponible es cero, bajo si disponible está entre 1 y el mínimo inclusivo, suficiente si supera el mínimo.
4. **Clientes/pedidos:** clientes registrados opcionales, compradores ocasionales, snapshots históricos, pedidos de envío a domicilio o recogida, estados e historial.
5. **Pagos:** pagos manuales completos, parciales, múltiples y contraentrega al recibir dinero; saldo pendiente permitido al entregar. No se permiten sobrepagos.
6. **Envíos/recogida:** una entrega completa, seguimiento manual, confirmación de recogida en tienda y resumen PDF.
7. **Dashboard/reportes:** ventas, recaudos y cuentas por cobrar separados; variantes, clientes, estado de pedidos y modalidad de entrega; filtros y CSV.
8. **Comprobantes:** PDF de pedidos, pagos recibidos y resúmenes de entrega, imprimibles o compartibles manualmente; no son factura electrónica.
9. **Respaldo:** copia automática diaria, siete copias automáticas retenidas, copia manual y exportación cifrada a USB/otra ruta; restauración validada y recuperable. Incluir base, imágenes, logo y archivos de negocio necesarios.

Los únicos canales de pedido son `WHATSAPP` y `PRESENCIAL`; el canal solo registra el origen. No hay integración con WhatsApp. El total del pedido es la suma de los precios históricos de variante por cantidad más el envío aplicable. No se aplican descuentos ni promociones. La facturación electrónica DIAN no forma parte del MVP. La ejecución diaria automática se diseña con Windows Task Scheduler y modo de mantenimiento sin API; si el equipo está apagado, la tarea se configura para ejecutarse al volver a estar disponible. No depender de que la ventana de Ranik permanezca abierta.

## Funcionalidades FUERA DEL MVP / FASE FUTURA

- Promociones, códigos promocionales, descuentos porcentuales, de valor fijo o manuales y entidades asociadas.
- Devoluciones físicas, compensaciones, reembolsos de pagos y movimientos de inventario por retorno de mercancía.
- En el flujo ordinario, cancelar pedidos que tengan algún Payment vigente `RECEIVED`. `VOIDED` solo corrige con auditoría un registro ingresado por error que no representa dinero recibido. Si el pedido fue registrado por error pero sí se recibió dinero, requiere resolución administrativa fuera del flujo ordinario; no se crean entidades de devolución, reembolso o crédito.

Estas funciones podrán diseñarse posteriormente sin añadir ajustes de saldo alternativos durante el MVP.

## También fuera del MVP

- Cuentas de clientes, multiusuario, roles, acceso remoto y sincronización cloud.
- WhatsApp Cloud API, lectura/automatización de conversaciones, bot y campañas automáticas.
- Pasarelas de pago, conciliación bancaria y pagos con tarjeta integrados.
- Ecommerce público y aplicación móvil para clientes.
- GPS, seguimiento en tiempo real e integraciones con transportadoras.
- Multi-almacén, multi-sucursal, usuarios/roles complejos y multi-moneda.
- Producción, recetas, inventario de materias primas y lotes/vencimientos.
- Logística inversa automatizada, reemplazos y autorización RMA compleja.
- Pronósticos, BI avanzado, comisiones, fidelización y analítica predictiva.
- Factura electrónica y cualquier documento que se presente como factura fiscal.
- Microservicios, Docker, Kafka, PostgreSQL, hosting, VPS o servicios cloud obligatorios.
- La fase de diseño no incluye implementación del instalador; la distribución final sí deberá incluir un runtime Java compatible para que el vendedor no instale Java, Node o Maven ni ejecute comandos.

## Criterios funcionales de aceptación para planear

- Variantes inactivas no aparecen en pedidos nuevos y siguen disponibles para consultar pedidos/movimientos históricos.
- Confirmar pedido reserva todas sus variantes atómicamente; cantidad reservada se calcula desde reservas activas; cancelar antes del despacho las libera.
- Despachar o recoger una sola vez consume reserva y stock físico y registra la transición correcta.
- Cliente puede ser opcional; snapshots siguen completos según canal/modo de entrega; ocasionales participan en totales.
- `total_pedido = SUM(OrderItem.line_total_cop) + shipping_cop`; cada línea conserva precio y total históricos y no tiene descuento.
- `saldo_pendiente = total_pedido - SUM(pagos_recibidos)`. Se rechaza un pago mayor que el saldo; estados derivados `SIN_PAGO/PARCIAL/PAGADO` son correctos y pedido de total cero es `PAGADO`.
- Registrar únicamente dinero recibido; pagos pueden ser parciales/múltiples y contraentrega se registra al cobrar; permitir entrega con saldo y no alterar estado del pedido por el estado de pago.
- No cancelar pedido con pagos vigentes `RECEIVED`; correcciones de registros de pago erróneos se anulan con razón y no representan un reembolso real.
- Recaudos, ventas y cuentas por cobrar dan cifras distintas y conciliables; snapshots sobreviven a cambios de cliente/catálogo.
- Restauración valida SQLite, versión, medios y copia previa; ante interrupción vuelve al archivo anterior. Los datos del negocio permanecen bajo la protección de la cuenta Windows.
- Los PDFs comerciales usan información histórica del pedido/pago, incluyen el perfil y logo disponibles, y se guardan por el diálogo de Electron; no consultan precios actuales ni modifican pedidos/pagos. Pagos previos a V10 indican saldo posterior no disponible, sin reconstrucción.

## Decisiones tomadas en este diseño

- **Sin `CustomerAddress`:** no existe necesidad MVP para administrar varias direcciones; el pedido copia los datos de entrega y contacto.
- **UUID texto uniforme:** todas las PK/FK funcionales usan `String` UUID canónico de 36 caracteres en SQLite `VARCHAR(36)`; es el único identificador demostrado por la prueba actual.
- **Reservas derivadas:** mantener `InventoryReservation` como única fuente de cantidad reservada y eliminar el contador duplicado `Inventory.quantity_reserved` en el modelo funcional.
- **Producto base/variante:** precio/SKU/stock pertenecen a variante; descripciones/fotos a base.
- **Cliente ocasional:** `customer_id` nullable con snapshots no nulos necesarios en CustomerOrder.
- **Envío/recogida y pago:** dos modos del cumplimiento; estados financieros y de pedido independientes; saldo permitido al entregar.
- **Canal de pedido:** exclusivamente `WHATSAPP` o `PRESENCIAL`; identifica origen y no activa integración.
- **Métodos manuales de pago:** efectivo, transferencia, Nequi y `OTRO`; para `OTRO` se captura una etiqueta personalizada en el pago, sin mantener un catálogo separado en el MVP.
- **Promociones y devoluciones/reembolsos:** fuera del MVP y reservados para fase futura; no habrá tablas, relaciones ni ajustes alternativos del saldo en la primera entrega.
- **`BackupHistory` independiente:** registra operaciones locales, sin FK artificial con StoreProfile.
- **Acceso local:** Ranik Store depende de la autenticación de la cuenta Windows del propietario y abre directamente dentro de esa sesión. No implementa PIN, autenticación propia, recuperación ni bloqueo por inactividad.
- **Exportación de backups:** AES-256-GCM, Argon2id, salt/nonce aleatorios y parámetros KDF versionados en metadatos. Contraseña solicitada al exportar y restaurar; nunca se guarda contraseña ni clave derivada y se verifica autenticidad/integridad antes de aceptar restauración.
- **Retención de backups:** conservar siete copias automáticas exitosas; no eliminar copias manuales por esa política.

## Decisiones aprobadas y temas técnicos para implementación

Las decisiones funcionales del MVP están cerradas. Los siguientes puntos son comprobaciones/selecciones técnicas de implementación, no bloqueos de diseño ni decisiones funcionales pendientes:

- **PDF:** PDFBox 3.0.8 con licencia Apache 2.0; generación local compatible con Java 21 y guardado mediante el diálogo nativo de Electron.
- **Windows Task Scheduler:** Electron registra o actualiza una tarea diaria para la cuenta interactiva actual, con privilegio mínimo, `StartWhenAvailable` y modo de mantenimiento Java sin REST. No guarda la contraseña de Windows; la tarea se ejecuta cuando esa cuenta tiene una sesión iniciada y recupera una programación omitida al volver a estar disponible. Debe validarse su ejecución con el runtime empaquetado en cada Windows objetivo antes de distribuir.
- **Argon2id/cifrado:** seleccionado `org.bouncycastle:bcprov-jdk18on:1.87` para Argon2id; AES-256-GCM usa JCE. La contraseña de exportación nunca se almacena.

## Secuencia de implementación aprobada

1. Catálogo y variantes.
2. Inventario y reservas.
3. Clientes, pedidos y entregas.
4. Pagos y reportes.
5. Perfil de tienda y PDF.
6. Backups y restauración.

Las validaciones técnicas correspondientes se planificarán dentro de cada etapa, manteniendo V1 y las pruebas de persistencia aprobadas intactas y usando migraciones versionadas posteriores.
