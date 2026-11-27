# Módulos funcionales

## Principios

- Un solo administrador local en el MVP. Los pedidos recibidos por WhatsApp Business, pagos y envíos se registran manualmente.
- No hay integración con WhatsApp, pasarela de pagos ni transportadoras; no se consulta un servicio externo para operar.
- Los productos son bienes terminados. No hay recetas, materias primas, producción ni consumo de insumos.
- Los pedidos, pagos, movimientos de inventario y cambios de estado se conservan como historia. Los registros referenciados se desactivan o anulan con razón; no se borran físicamente.
- El MVP no genera factura electrónica.

## 1. Dashboard

- **Propósito:** mostrar trabajo pendiente y resultados recientes para priorizar la jornada.
- **Administra/muestra:** ventas por fecha de pedido, recaudos por fecha de pago, cuentas por cobrar, pedidos por estado, variantes más vendidas y alertas de disponibilidad.
- **Operaciones:** elegir periodo, abrir listas filtradas y crear pedido.
- **Reglas:** mostrar periodos día/semana/mes; distinguir importe de pedidos, pagos recibidos y saldo pendiente calculado como total del pedido menos pagos recibidos válidos. Los pedidos cancelados se excluyen de ventas. Incluir pedidos ocasionales en agregados.
- **Dependencias:** pedidos, pagos, inventario, envíos.
- **MVP:** sí, indicadores y accesos básicos. Fuera: pronósticos, metas complejas y analítica predictiva.

## 2. Productos

- **Propósito:** mantener el catálogo de productos terminados que Ranik vende.
- **Administra:** producto base con origen, región, variedad, proceso, notas de sabor, perfil de tueste, descripción comercial e imágenes locales; variantes vendibles con SKU, presentación/peso, molienda (grano o molido), precio COP, inventario, stock mínimo y estado.
- **Operaciones:** crear/editar/desactivar base y variantes, cargar fotos desde el equipo, buscar por nombre/SKU y filtrar por origen, región, variedad, proceso, molienda, presentación y disponibilidad.
- **Reglas:** una variante representa una combinación que se comercializa; no se generan combinaciones automáticamente. Cada variante tiene SKU y stock propios. Los gramos de presentación describen el paquete y no son una cantidad de inventario. Los atributos descriptivos e imágenes del producto base no generan variantes ni stock. Cambios de catálogo no alteran snapshots históricos. No borrar variantes con movimientos/pedidos: desactivar.
- **Dependencias:** una categoría obligatoria, inventario y pedidos; OrderItem conserva base, SKU, presentación, molienda y precio.
- **MVP:** sí, bases, variantes, imágenes locales y filtros enumerados. Fuera: recetas, producción y costos de fabricación.

## 3. Inventario

- **Propósito:** conocer existencias físicas disponibles y reservar unidades para pedidos confirmados.
- **Administra:** existencias físicas, disponibilidad/reservas calculadas por variante, stock mínimo por variante, movimientos y notas de ajuste.
- **Operaciones:** registrar entrada, ajuste positivo/negativo con razón, consultar historial, ver bajo mínimo y reservar/liberar/despachar desde el flujo de pedidos.
- **Reglas:** cada movimiento lleva cantidad positiva; su tipo determina si aumenta o disminuye. Una reserva reduce disponible, no stock físico. Al confirmar se reserva todo el pedido; despacho consume la reserva y registra SALE_OUT; cancelación previa al despacho libera la reserva. No se admite físico ni disponible negativo ni doble consumo. Agotado = disponible cero; bajo = disponible mayor que cero y menor o igual al mínimo; suficiente = disponible mayor que el mínimo.
- **Dependencias:** productos, pedidos y envíos.
- **MVP:** sí, para bienes terminados. No incluye compras a proveedores, lotes, vencimientos ni fabricación.

## 4. Clientes

- **Propósito:** mantener datos de contacto para registrar pedidos y consultar historial.
- **Administra:** nombre, teléfono WhatsApp normalizado, correo opcional, notas operativas, estado y fechas.
- **Operaciones:** alta, búsqueda, edición, consulta de pedidos, desactivación; asociar pedido a cliente registrado o registrarlo como ocasional.
- **Reglas:** no exigir ficha para comprador ocasional. CustomerOrder conserva snapshots de comprador/contacto necesarios y `customer_id` puede ser nulo. Teléfonos no tienen que ser únicos; cambios de contacto no alteran pedidos previos. No guardar conversaciones ni información sensible innecesaria. Ocasionales cuentan en reportes generales sin inflar clientes registrados.
- **Dependencias:** pedidos.
- **MVP:** sí, fichas básicas y pedidos ocasionales. No hay cuentas de cliente, portal, direcciones múltiples ni sincronización de contactos.

## 5. Pedidos

- **Propósito:** registrar manualmente la venta acordada por WhatsApp o presencialmente. El canal identifica únicamente el origen del pedido.
- **Administra:** cliente opcional/ocasional, canal (`WHATSAPP` o `PRESENCIAL`), fecha, variantes y snapshots de base/SKU/presentación/molienda/precio, cantidad, subtotal, costo de envío, total, modalidad de entrega, datos históricos del comprador/destinatario, notas y estado.
- **Operaciones:** crear/editar pedido antes de preparación, confirmar, avanzar estado, cancelar con motivo, ver línea de tiempo e imprimir/consultar resumen.
- **Reglas:** cada línea se calcula con precio vigente de la variante por cantidad; total = suma de líneas + costo de envío aplicable. Se congelan precios y totales históricos, sin descuentos. Modalidad `ENVIO_DOMICILIO` exige destinatario y dirección; `RECOGIDA_TIENDA` no exige dirección ni transportadora. Confirmar reserva todo el stock atómicamente; si falta una unidad no se confirma parcialmente. Cancelar antes del despacho con motivo libera reservas cuando existan; en preparación también puede cancelarse. Si el pedido tiene algún Payment vigente en estado `RECEIVED`, no se puede cancelar en el MVP, porque aún no hay flujo de reembolso; los casos excepcionales se resuelven fuera del sistema. Enviado y entregado no admiten cancelación ordinaria ni reapertura. Pedido y pago son ciclos independientes y se puede entregar con saldo pendiente. Cada transición se registra.
- **Dependencias:** clientes, productos, inventario, pagos y envíos.
- **MVP:** sí, pedidos de entrega completa o recogida y clientes ocasionales. Fuera: carrito web, importación de WhatsApp, entregas parciales y edición comercial posterior al despacho.

## 6. Pagos

- **Propósito:** registrar entradas manuales de dinero asociadas a un pedido.
- **Administra:** uno o varios pagos recibidos por pedido, método (efectivo, transferencia, Nequi u otro método configurado), valor COP, fecha, referencia opcional y notas.
- **Operaciones:** registrar dinero recibido (incluido contraentrega al cobrar), consultar saldo e historial; corregir un registro ingresado por error conservando su motivo.
- **Reglas:** solo se registran pagos efectivamente recibidos. Se permiten pagos parciales y múltiples pagos. `saldo_pendiente = total_pedido - SUM(pagos_recibidos)`; los pagos válidos no pueden superar el saldo pendiente. Estado derivado `SIN_PAGO/PARCIAL/PAGADO` no cambia el pedido. Se permite despachar/entregar con saldo pendiente. Los métodos conocidos incluyen efectivo, transferencia y Nequi; el método `OTRO` conserva una etiqueta configurable.
- **Dependencias:** pedidos. El MVP no cancela pedidos con pagos recibidos y no registra salidas de dinero.
- **MVP:** sí, pagos manuales completos/parciales/múltiples y contraentrega al recibir. Fuera: pasarela, conciliación bancaria automática, cuotas financiadas, intereses, devoluciones y reembolsos.

## 7. Envíos

- **Propósito:** registrar el cumplimiento por envío a domicilio o recogida en tienda.
- **Administra:** pedido asociado, modalidad, transportadora/mensajero y guía opcionales, o marca de preparado/recogido; fechas, estado y observaciones.
- **Operaciones:** preparar envío, marcar en tránsito/entregado o incidencia; marcar listo para recoger y confirmar recogida.
- **Reglas:** un cumplimiento completo por pedido. Despacho consume reserva y crea salida una sola vez. Recogida no requiere dirección ni transportadora y conserva fecha/hora de entrega y quién la recibió. Los estados logísticos no dependen del estado de pago; una entrega con saldo se permite y queda visible. No se sincronizan estados externos.
- **Dependencias:** pedidos e inventario.
- **MVP:** sí, seguimiento manual básico. Fuera: etiquetas, tarifas calculadas por transportadora, tracking automático y múltiples paquetes.

## 8. Promociones — FUERA DEL MVP / FASE FUTURA

En el MVP no habrá módulo de promociones, códigos promocionales ni descuentos porcentuales, fijos o manuales. El pedido se calcula con el precio histórico de cada variante por cantidad más el envío que corresponda. Se conserva la posibilidad de diseñar promociones en una fase posterior sin incorporarlas al modelo actual.

## 9. Reportes

- **Propósito:** responder preguntas operativas y apoyar decisiones del propietario.
- **Administra/muestra:** ventas por fecha de pedido, recaudos por fecha de pago, cuentas por cobrar, variantes vendidas, compras por cliente registrado/ocasional, clientes nuevos/recurrentes, pedidos y modalidad de entrega.
- **Operaciones:** filtrar periodo, cliente y variante, ordenar y exportar CSV local.
- **Reglas:** ventas = suma de totales de pedidos no cancelados; recaudos = pagos recibidos por fecha de pago; cuentas por cobrar = suma de saldos pendientes no negativos de pedidos vigentes. Pedidos cancelados se separan. Toda cifra define fechas. Ocasionales se agregan como grupo, sin contarlos como fichas de cliente.
- **Dependencias:** lectura de pedidos, pagos, líneas e inventario.
- **MVP:** sí, reportes tabulares sencillos y CSV. Fuera: BI, previsión y exportación a servicios cloud.

## 10. Configuración de la tienda

- **Propósito:** guardar datos usados en encabezados, formatos y operación local.
- **Administra:** nombre comercial, logo local, teléfono/WhatsApp, dirección, ciudad/departamento, datos para comprobantes, moneda COP, formato de fechas, zona horaria `America/Bogota` y preferencias generales.
- **Operaciones:** consultar y editar perfil; fijar preferencias; configurar/cambiar PIN, bloqueo por intentos e inactividad; restablecerlo tras autenticación mediante Windows; generar PDF de pedido, pago recibido y resumen de entrega.
- **Reglas:** una sola fila/perfil en el MVP; validar datos y no cambiar snapshots históricos. PIN nunca en claro; restablecer exige una comprobación de identidad de Windows, no basta con tener abierta la app ni una sesión de Windows desbloqueada. El propietario configura un PIN nuevo sin conocer el anterior; el PIN anterior nunca se recupera ni muestra. El verificador se almacena fuera de SQLite de negocio y el procedimiento no elimina ni modifica esa base, imágenes, backups ni otros archivos del negocio. PDF es comprobante no fiscal, con opciones locales para guardar/imprimir y adjuntar manualmente a WhatsApp.
- **Dependencias:** presentación, documentos/resúmenes y reportes.
- **MVP:** sí, perfil, bloqueo local de seis dígitos y PDF de comprobantes no fiscales. Fuera: factura electrónica, sucursales, multiempresa y roles complejos.

## 11. Devoluciones y reembolsos — FUERA DEL MVP / FASE FUTURA

El MVP no registra devoluciones físicas, compensaciones, movimientos de inventario por devolución ni reembolsos. Se diseñarán como un flujo integral en una fase posterior, incluyendo sus efectos sobre inventario, pagos e historial financiero. No se alteran los movimientos normales de entrada, ajuste, venta, daño y pérdida definidos para el MVP.

## 12. Copias de seguridad y restauración

- **Propósito:** mantener recuperable la base local ante daño, reinstalación o cambio de equipo.
- **Administra:** historial de respaldos automáticos locales, exportaciones cifradas, restauraciones, resultado, ruta, checksum y versión de esquema.
- **Operaciones:** copia automática diaria, copia manual, exportar a USB/otra ruta, cifrar con contraseña, validar/restaurar y consultar último resultado.
- **Reglas:** conservar las últimas siete automáticas exitosas y no eliminar copias manuales por esa política; incluir SQLite y archivos de imagen/logo; usar Online Backup API o mecanismo equivalente, staging, checksum, `integrity_check`, compatibilidad de esquema, copia previa y reemplazo recuperable. Exportaciones protegidas con AES-256-GCM y una clave derivada con Argon2id, salt/nonce aleatorios y parámetros versionados en el archivo. Solicitar la contraseña al exportar y al restaurar; nunca almacenarla ni guardar la clave derivada. Verificar autenticidad e integridad antes de aceptar la restauración. La programación debe ejecutarse aunque la app cierre; usar tarea de Windows en modo mantenimiento cuando quede validada durante la implementación.
- **Dependencias:** ciclo de vida de base, migraciones y sistema de archivos local.
- **MVP:** sí, automatización diaria, siete copias, exportación cifrada y restauración recuperable. Fuera: nube y envío automático.

