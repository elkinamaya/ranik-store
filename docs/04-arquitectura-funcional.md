# Arquitectura funcional

## Decisión general

Se mantiene el monolito modular validado: Electron + React/TypeScript/Vite y una aplicación Spring Boot con SQLite/Flyway. No se introducen microservicios, Docker, Kafka, PostgreSQL ni servicios cloud. Electron sigue siendo el proceso de escritorio; Spring Boot es el único backend de negocio y sirve los estáticos compilados en producción.

## Backend Spring Boot

### Módulos

- `catalog`: ProductBase, ProductVariant, ProductImage y consultas del catálogo.
- `inventory`: Inventory, InventoryMovement y InventoryReservation; disponibilidad se calcula desde reservas activas, sin contador duplicado.
- `customers`: Customer y búsqueda.
- `orders`: CustomerOrder, OrderItem, OrderStatusHistory; orquesta confirmación/cancelación y coordina inventario, pagos y envíos mediante interfaces de aplicación.
- `payments`: Payment; dueño del registro de dinero realmente recibido y cálculo del saldo del pedido.
- `shipping`: Shipment y cumplimiento a domicilio/recogida; coordina consumo de reservas con Orders/Inventory.
- `reports`: consultas agregadas separando ventas, recaudos y cuentas por cobrar; no duplica tablas transaccionales.
- `documents`: genera PDF local para pedidos, pagos y entregas desde snapshots; expone los endpoints de documentos y no altera datos transaccionales.
- `storeconfig`: StoreProfile y preferencias comerciales/locale.
- `backup`: BackupHistory y casos de copia/restauración de DB y medios; modo mantenimiento independiente.
- `shared`: errores API, reloj, configuración, formatos y componentes comunes mínimos. No convertirlo en un cajón de reglas de negocio.

Dependencias entre módulos por casos de uso/interfaces, evitando referencias circulares. Orders puede coordinar `reserveOrder`; Inventory conserva reglas/transacción. Documents consume vistas de lectura; no recalcula precio ni inventario. Una fase posterior podrá formalizar eventos internos; no hace falta bus distribuido.

### Capas y paquetes

Organización por módulo y capas dentro de cada módulo:

```text
co.ranikstore
  catalog/{api,application,domain,persistence}
  inventory/{api,application,domain,persistence}
  customers/{api,application,domain,persistence}
  orders/{api,application,domain,persistence}
  payments/{api,application,domain,persistence}
  shipping/{api,application,domain,persistence}
  reports/{api,application,persistence}
  documents/{api,application,rendering}
  storeconfig/{api,application,persistence}
  backup/{api,application,infrastructure,persistence}
  shared/{api,domain,infrastructure}
```

- **api:** controllers, DTO request/response, validaciones HTTP; no exponer entidades JPA.
- **application:** casos de uso/servicios, coordinación y frontera transaccional.
- **domain:** reglas, value objects y estados sin dependencias de web.
- **persistence:** entidades JPA, repositorios y consultas específicas SQLite.
- **infrastructure:** acceso a archivos, SQLite backup, reloj u otros adaptadores del sistema.

Para un MVP de escala pequeña se puede mantener una sola entidad de dominio como entidad JPA cuando no complique reglas; se preserva separación DTO/API y servicio.

### REST y validación

- API funcional con prefijo `/api/v1`; conservar `/api/desktop/ping` como endpoint técnico hasta que la fase de implementación decida migrarlo.
- Recursos: `/product-bases`, `/product-bases/{id}/images`, `/product-variants`, `/customers`, `/orders`, `/orders/{id}/payments`, `/shipments` (incluye recogida), `/reports/...`, `/documents/orders/{id}.pdf`, `/documents/payments/{id}.pdf`, `/documents/shipments/{id}.pdf`, `/store-profile`, `/store-profile/logo`, `/backups`.
- La implementación vigente conserva las rutas ya usadas por catálogo e inventario: clientes expone `GET/POST /api/customers`, `GET/PUT /api/customers/{id}` y `PATCH /api/customers/{id}/status`; no se migra el prefijo general en esta etapa.
- `GET` consulta, `POST` crea o ejecuta transición, `PUT/PATCH` modifica datos editables, `DELETE` se reserva para borradores sin referencias (preferir `active=false`). Estados se cambian con comandos explícitos como `POST /orders/{id}/confirm` y no editando `status` libremente.
- Paginación/filtros/orden explícitos; fechas ISO; importes enteros COP en JSON. DTOs restringen longitud, rangos y enum conocidos. Validación de negocio se repite en el servicio aunque haya validación en React.
- Para operaciones de dinero/transición con posible reintento se recomienda clave de idempotencia única por operación, guardada localmente, definida antes de implementar endpoints.

### Errores y transacciones

- Un `@RestControllerAdvice` traduce errores a `ProblemDetail` (RFC 9457) con `type`, `title`, `status`, `detail` seguro, `instance`, `code` estable y errores de campo opcionales.
- Usar 400 para formato/validación; 404 para recurso inexistente; 409 para conflicto de estado/stock/saldo/idempotencia; 422 opcional para regla semántica si se fija como convención; 500 con identificador de diagnóstico sin stacktrace al renderer.
- Casos de uso que confirman pedido y crean reservas, despachan/recogen, reciben pago o corrigen un registro erróneo son transacciones. Historial y movimiento físico se guardan con el estado principal. `saldo_pendiente = total_pedido - SUM(pagos_recibidos)`. El servicio impide sobrepagos y deriva `SIN_PAGO/PARCIAL/PAGADO`; el estado financiero es independiente de la entrega. En el MVP no se puede cancelar un pedido con un Payment vigente `RECEIVED`, porque no existe flujo de reembolso.
- No hacer red ni tareas largas dentro de una transacción. En SQLite manejar concurrencia de escritor, `SQLITE_BUSY`, actualizaciones condicionales y versiones; operaciones de archivo de backup/restauración tienen protocolo propio y no simulan ser una transacción SQL.
- Flyway es la única autoridad de cambios de esquema; Hibernate valida, no crea ni actualiza tablas automáticamente.

## React/TypeScript

### Estructura propuesta

```text
frontend/src/
  app/{App,router,providers,layouts}/
  features/
    dashboard/ products/ inventory/ customers/ orders/ payments/
    shipping/ reports/ store-config/ backups/ documents/
  components/{ui,forms,tables,feedback}/
  api/{client,errors,contracts}/
  hooks/
  lib/{formatters,validation,dates}/
  styles/
  types/
```

Las páginas y formularios de una funcionalidad permanecen junto a `features/<feature>`; solo componentes usados ampliamente van a `components`.

### Rutas

- `/dashboard`
- `/products`, `/products/new`, `/products/:id` (producto base y variantes)
- `/inventory`, `/inventory/movements`
- `/customers`, `/customers/:id`
- `/orders`, `/orders/new`, `/orders/:id`
- `/payments` y detalle desde `/orders/:id`
- `/shipments` (envío/recogida), `/reports`
- `/settings/store`, `/settings/backups`

La navegación usa una ruta por pantalla y conserva filtros importantes en query params cuando convenga. La ruta desconocida lleva a una pantalla 404 dentro de AppShell.

Promociones/descuentos y devoluciones/reembolsos quedan FUERA DEL MVP / FASE FUTURA: no se habilitan módulos backend/frontend, rutas ni tablas correspondientes en esta entrega.

### Estado y API

- Estado efímero (diálogo, filtros no compartidos, formulario) se queda local a la página.
- Datos persistentes vienen del backend; no duplicar reglas ni usar `localStorage` como base de negocio.
- Un `apiClient` tipado centraliza `fetch`, parseo de `ProblemDetail`, timeout y manejo de errores. El renderer no conoce el token ni hace llamadas arbitrarias: mantener la frontera preload/IPC actual. Para el MVP se amplía la API segura de preload con operaciones concretas, o se define un puente acotado por dominios; no exponer `ipcRenderer` genérico.
- Usar caché/invalidation de datos del servidor con hooks; si se incorpora una librería como TanStack Query, fijar versión en la fase de implementación. No introducir un store global antes de que aparezca estado compartido real.
- Formularios usan esquemas compartidos conceptualmente con API, pero el backend es autoridad final. Validar COP como entero, cantidades de paquetes, gramos de presentación (descriptivo, no stock), teléfono y fechas; normalizar antes de enviar. Cliente en pedido es opcional; dirección se exige solo para ENVIO_DOMICILIO.
- No almacenar credenciales/secretos en renderer ni persistir tokens.

### Acceso local y documentos

Ranik Store se abre directamente dentro de la sesión de la única cuenta Windows del propietario. El MVP no implementa autenticación, PIN, recuperación ni bloqueo por inactividad propios. No existe configuración de acceso local ni tabla/verificador de PIN. Esta decisión no modifica el token técnico de sesión: Electron Main lo genera y el backend lo continúa validando para las solicitudes locales.

El perfil único del negocio se persiste en SQLite. El logo elegido mediante el diálogo nativo se valida y almacena fuera de la carpeta de instalación, bajo `app.getPath('userData')`; React no recibe rutas locales ni acceso genérico al sistema de archivos.

PDF se genera localmente desde snapshots del pedido/pago/entrega, con perfil y logo actual donde corresponda. Se exporta mediante diálogo Save As de Electron y después el propietario lo imprime o adjunta en WhatsApp de forma manual. Nunca se etiqueta “factura electrónica”.

Los endpoints son `GET /api/documents/orders/{orderId}.pdf`, `GET /api/documents/payments/{paymentId}.pdf` y `GET /api/documents/shipments/{shipmentId}.pdf`. Apache PDFBox 3.0.8 (Apache License 2.0) genera los archivos en Java; Electron Main valida la respuesta PDF y abre el diálogo nativo para guardarla. Los importes se expresan en COP sin decimales y las fechas se muestran en `America/Bogota`. Los documentos incluyen snapshots históricos, el perfil/logo cuando existen y un aviso de que no son fiscales. El saldo posterior a pagos registrados antes de V10 queda explícitamente no disponible; no se reconstruye. Los PDFs se generan bajo demanda y no cambian pedidos ni pagos.

### Reutilización y calidad

Usar el sistema visual de `01-identidad-visual.md`, rutas con carga/error/vacío consistentes, componentes comunes, TypeScript estricto, accesibilidad por teclado y contraste AA. La interfaz debe mostrar errores de conflicto (p. ej. stock cambiado desde otra acción) sin descartar el formulario.

## Límites de confianza local

Se conserva backend en `127.0.0.1`, puerto dinámico, token generado por Electron Main y enviado por canal stdin, filtro de sesión para API, health check autenticado y navegación cerrada. El renderer solo accede a operaciones concretas permitidas por preload/contextBridge; no se expone `ipcRenderer` genérico ni un cliente HTTP irrestricto. `contextIsolation`, sandbox y `nodeIntegration=false` continúan activos. Esta arquitectura no equivale a aislamiento frente a malware que ejecuta como el mismo usuario Windows. El acceso a Ranik depende de la protección de la cuenta Windows y los archivos SQLite no se cifran.

## Datos locales, respaldos y distribución

- SQLite, fotos de productos, logo y PDFs se guardan bajo una carpeta de datos persistente por usuario Windows, fuera de la carpeta de instalación. Imágenes usan rutas relativas en manifiestos de respaldo y nombres inmutables derivados de contenido.
- Backup crea snapshot SQLite con Online Backup API o equivalente, incorpora los medios, manifiesto, checksums, versión de esquema y estado de operación. Restauración detiene escrituras, crea copia completa previa, restaura a staging, valida integridad/esquema/medios y sustituye de forma controlada con rollback al archivo previo si falla.
- Electron registra o actualiza una tarea diaria del Programador de tareas de Windows para la cuenta interactiva actual, con privilegio mínimo y sin guardar su contraseña. La tarea inicia Java en modo mantenimiento sin servidor REST ni interfaz y se confirma consultando su definición; `StartWhenAvailable` permite ejecutar una hora omitida cuando vuelva a estar disponible una sesión de la cuenta. El backend usa bloqueo de archivo e idempotencia diaria, conserva siete copias automáticas exitosas y no elimina las manuales. El historial y la última copia automática se consultan desde Configuración. Los errores técnicos de programación y ejecución quedan en los registros de diagnóstico locales. La operación de la tarea debe verificarse en el runtime y las versiones de Windows objetivo antes de distribuir.
- Distribución final incluye runtime Java 21 mínimo necesario en recursos de la app y la aplicación compilada. Node, npm, Maven y herramientas de desarrollo no se solicitan al vendedor. Los datos permanecen fuera de recursos instalados para sobrevivir actualizaciones/reinstalaciones.
- Exportar con AES-256-GCM y Argon2id mediante Bouncy Castle `bcprov-jdk18on:1.87` (licencia permisiva Bouncy Castle); AES-GCM usa JCE. El formato guarda salt/nonce aleatorios y parámetros KDF versionados. Solicitar la contraseña al exportar y nuevamente al restaurar; nunca almacenar contraseña ni clave derivada. Verificar autenticidad e integridad antes de aceptar la restauración. El dueño conserva la contraseña; perderla impide abrir esa exportación. La contraseña de copia es independiente de la autenticación de Windows.

