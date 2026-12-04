# Decisiones técnicas y verificaciones de Fase 3

Este documento concentra las tres revisiones solicitadas y decisiones de seguridad/operación que necesitan ubicación estable. Es diseño: no cambia código, dependencias, pruebas ni migraciones.

## 1. Identificadores: UUID textual uniforme

### Evidencia inspeccionada

- `SampleParent.id` y `SampleRecord.id` son `String`, se asignan con `UUID.randomUUID().toString()` y no usan `@GeneratedValue`.
- V1 declara `id VARCHAR(36) PRIMARY KEY`; la FK `sample_record.parent_id` también es `VARCHAR(36)`.
- `PersistenceIntegrationTest` persiste las dos entidades, consulta el registro, comprueba FK inválida y reinicia con la misma base temporal. Por lo tanto, ese mapeo UUID textual sí está demostrado con el stack instalado.
- `SampleRecord.quantity` es `long`, V1 lo declara `BIGINT`, y la prueba verifica que se recupera como 7. Esto demuestra un campo numérico largo, no un ID Long.
- No hay entidad, migración ni caso de prueba con ID `Long`, autogeneración `IDENTITY`/secuencia o tipo Java `UUID` mapeado directamente por Hibernate.
- El JAR construido contiene Hibernate Core y Community Dialects 7.4.15.Final, SQLite JDBC 3.54.1.0 y Flyway 12.11.0, gestionados con Spring Boot 4.2.0. La prueba de persistencia aprobada se ejecutó con esa combinación.

### Recomendación

Usar en todas las entidades funcionales IDs UUID canónicos lowercase de 36 caracteres, representados como `String` Java y `VARCHAR(36)` SQLite. Generar en la aplicación con `UUID.randomUUID().toString()` antes de persistir. Todas las PK/FK deben compartir exactamente esa representación; restricciones de longitud y validación Java evitan valores mal formados. No mezclar IDs Long/UUID.

Es la opción de menor riesgo porque replica el mapeo probado; no presupone que `GenerationType.IDENTITY` o una estrategia de secuencia numérica funcionen igual en el dialecto SQLite usado. UUID como `java.util.UUID` con almacenamiento CHAR/VARCHAR puede ser válido, pero no es el mapping probado; si se prefiere por tipado, primero requiere una prueba de integración con Hibernate 7.4/SQLite del proyecto. Los importes y otras cantidades monetarias siguen usando Long/SQLite INTEGER; esa decisión es independiente de los IDs.

Hibernate 7.4 expone una opción para elegir el JDBC type preferido para UUID y permite override local de tipos; el dialecto decide cómo expresar el tipo SQL. Por eso no se debe inferir el formato físico de la anotación Java sin validar el esquema. Véase [MappingSettings de Hibernate 7.4](https://docs.hibernate.org/orm/7.4/javadocs/org/hibernate/cfg/MappingSettings.html), [JdbcTypeCode](https://docs.hibernate.org/orm/7.4/javadocs/org/hibernate/annotations/JdbcTypeCode.html) y el [mapeo UUID de Hibernate 7.4](https://docs.hibernate.org/orm/7.4/userguide/html_single/#basic-mapping-uuid).

## 2. Reservas de inventario: derivar el total

Se comparan estas alternativas:

| Criterio | A. Sumar reservas activas | B. Guardar también `quantity_reserved` |
|---|---|---|
| Consistencia | Un solo origen de verdad: filas InventoryReservation en estado RESERVED. | Duplica el mismo dato; cada alta/liberación/consumo debe actualizar ambos lados exactamente una vez. |
| Complejidad | Consulta agregada con índice `(variant_id, status)`; cálculo agrupado para listas. | Consultas simples, pero necesita reconciliación y reparar cualquier deriva del contador. |
| Rendimiento esperado | Suficiente para una tienda pequeña y un usuario, con consulta agregada/paginada. | Algo más barata por lectura, sin beneficio relevante en el volumen previsto. |
| Integridad | Evita discrepancia contador-detalle; las transacciones siguen siendo obligatorias para concurrencia. | CHECK controla rangos del contador, pero no que iguale la suma de reservas en otra tabla. |

**Recomendación: alternativa A.** Mantener `Inventory.quantity_on_hand` como saldo físico operativo respaldado por InventoryMovement, y derivar reservado sumando filas `RESERVED`. Eliminar `Inventory.quantity_reserved` del modelo funcional. La disponibilidad de una variante es `quantity_on_hand - SUM(quantity de reservas RESERVED)`.

Al confirmar un pedido, abrir una transacción de escritura, recalcular disponibilidad por variante, insertar todas las reservas y cambiar estado; si cualquier línea falla, revertir todo. SQLite permite una sola transacción escritora a la vez; si una transacción que intenta pasar de lectura a escritura devuelve `SQLITE_BUSY`, reintentar la transacción completa con límite y volver a calcular. No reutilizar el resultado previo al retry. El detalle tiene índice `(variant_id, status)` y `UNIQUE(order_item_id)` para una sola reserva por línea. Despacho consume reserva, decrementa saldo físico y añade SALE_OUT atómicamente; cancelación actualiza RESERVED a RELEASED, sin movimiento físico. Se evita modificar stock por un campo editable.

Pruebas de integridad requeridas antes de implementar: dos confirmaciones simultáneas para la última unidad (una sola triunfa); falta de stock en una línea revierte reservas de todas las otras; `RESERVED -> CONSUMED` no puede repetirse; cancelación libera una vez; movimientos y saldo físico coinciden. Las pruebas de `RETURN_IN` y devoluciones se reservan para la fase futura que incluya devoluciones.

SQLite serializa escritores, pero una transacción deferred que primero lee puede no poder actualizarse si otra conexión escribió entre tanto. Se debe probar la forma concreta de iniciar/escalar la transacción con la versión JDBC del proyecto; `BEGIN IMMEDIATE` puede ser alternativa técnica si es compatible con la gestión transaccional Spring. Véase [SQLite Transactions](https://www.sqlite.org/lang_transaction.html) y [SQLite Isolation](https://www.sqlite.org/isolation.html).

## 3. Flyway y la migración técnica V1

### Hechos actuales

- El repositorio contiene `V1__create_sample_tables.sql`, que crea `sample_parent` y `sample_record`.
- La prueba usa un archivo SQLite temporal (`@TempDir`), aplica V1, verifica en `flyway_schema_history` que se aplicó una vez y abre de nuevo ese mismo archivo para comprobar que Flyway no la repite.
- La prueba reporta versión aplicada exactamente `1`. No verifica bases de otros perfiles Windows ni bases persistentes fuera de `@TempDir`.
- Electron configura la base normal en `app.getPath('userData')/ranik-store.db`. Una ejecución de escritorio puede aplicar V1 a esa base persistente. En esta revisión no se inspeccionó ni modificó un archivo de base de datos de perfil de usuario, así que no se afirma cuál sea su historial.

### Recomendación segura

Conservar V1 byte por byte e iniciar el esquema funcional en V2. V1 ya está en GitHub y puede estar aplicada en las bases de desarrollo; cambiarla puede hacer fallar la validación de checksum, ocultar deriva o provocar pérdida de datos. Flyway guarda versiones/checksum en el historial y espera migraciones versionadas incrementales; sus scripts se aplican en orden. Véanse [migraciones e historial Flyway](https://documentation.red-gate.com/fd/migrations-271585107.html) y [soporte/límites del driver SQLite](https://documentation.red-gate.com/flyway/reference/database-driver-reference/sqlite).

Las dos tablas `sample_*` pueden permanecer como residuo pequeño de la prueba en V1, sin uso funcional. No se recomienda editarlas/borrarlas de V1 ni ejecutar `repair` para silenciar checksum. Si se decide retirar esas tablas, hacerlo mediante una migración futura explícita, tras copia, lectura de conteos e integridad y demostración de que no contienen información que se deba conservar.

Antes de la primera migración funcional, inventariar en cada perfil/máquina de desarrollo la ruta `userData`, cerrar la aplicación, hacer copia verificable y leer `flyway_schema_history` (versión, checksum, éxito) y conteos de tablas técnicas. Si un entorno no tiene base, documentarlo como vacío; si difiere, no ejecutar migraciones hasta identificar y recuperar su origen. Migraciones SQLite se prueban sobre base vacía, copia de cada estado V1 conocido, base ya migrada y fallo/rollback. SQLite no admite migraciones concurrentes, por lo que el backend debe ser el único proceso que migra al iniciar.

Solo sería razonable reorganizar V1 antes de entregar a usuarios si se demuestra que todas las bases existentes son desechables, se respalda y archiva cada una, y se acuerda reconstruirlas desde cero. La decisión actual, al estar el spike en GitHub y haberse ejecutado en desktop, es mantener V1.

## 4. Pagos simples en el MVP; devoluciones futuras

El MVP no tiene devoluciones, reembolsos ni ajustes alternativos del saldo. El total histórico de pedido se calcula con la suma de sus líneas (precio snapshot por variante multiplicado por cantidad) más el costo de envío aplicable. El saldo se define como `saldo_pendiente = total_pedido - SUM(pagos_recibidos)`. Se permiten pagos parciales, varios pagos y contraentrega al recibir dinero; una transacción impide que el recaudo exceda el total. El estado se deriva como `SIN_PAGO`, `PARCIAL` o `PAGADO`; se puede entregar con saldo pendiente.

Para evitar saldo artificial sin un flujo de devolución, el MVP no permite cancelar un pedido después de que exista un Payment vigente `RECEIVED`. Un registro ingresado por error puede anularse con motivo; anular no representa una devolución de dinero ni modifica un pago realmente recibido.

Devoluciones físicas, `SalesReturn`, `SalesReturnItem`, `PaymentRefund`, descuentos y promociones son FUERA DEL MVP / FASE FUTURA. Su diseño se reconsiderará completo con las invariantes contables e inventario correspondientes; no se agregan tablas ni reglas de saldo sustitutas en esta etapa.

## 5. Acceso local

Ranik Store no mantiene un segundo mecanismo de autenticación en el MVP: se abre directamente dentro de la sesión de la única cuenta Windows del propietario y depende de la protección de esa cuenta. No se almacenan PIN, verificadores, contraseñas de Windows, intentos fallidos ni estado de bloqueo de la aplicación. No existe una entidad `LocalAccessSettings` ni una migración destinada a acceso local. Esta decisión no modifica el token técnico de sesión: Electron Main lo genera y el backend lo continúa validando para las solicitudes locales.

El acceso a archivos del negocio queda sujeto a los permisos de la cuenta Windows. La aplicación no cifra SQLite ni protege los datos frente a malware que se ejecute con los permisos del mismo usuario.

## 6. Respaldo diario, cifrado y restauración

### Programación

No ejecutar backups diarios solo desde `app.whenReady()`: si el vendedor cierra Ranik, no habría copia. Electron registra o actualiza una tarea programada Windows diaria para la cuenta interactiva actual, con privilegio mínimo y `StartWhenAvailable`. Se usa el token de la sesión iniciada en lugar de S4U para evitar exigir permisos de inicio de sesión por lotes a una cuenta estándar; no se guarda la contraseña de Windows. La tarea ejecuta el modo `--ranik.maintenance-backup` de Java 21 sin REST ni interfaz mientras esa cuenta tenga una sesión iniciada; si se omite la hora diaria, Windows la inicia cuando vuelve a estar disponible. Electron confirma el registro consultando de nuevo la definición de la tarea, informa si hay un problema y conserva la última copia exitosa. Los errores técnicos de programación se guardan en `diagnostics.log` y los de ejecución en `automatic-backup.log`, fuera de la carpeta de instalación. Antes de distribuir, validar registro, ejecución y retención con el runtime empaquetado en cada Windows objetivo.

La base se copia con SQLite Online Backup API o mecanismo JDBC que la use, no copiando a ciegas el `.db` mientras está abierto/WAL activo. SQLite ofrece una instantánea consistente de base viva; se valida apertura, `PRAGMA integrity_check`, versión Flyway y checksums. Medios se almacenan como archivos inmutables con nombres por contenido/hash y se incluyen en manifiesto/copia; para completar snapshot se verifica que todos los paths referenciados estén presentes. Retener exactamente últimas siete automáticas exitosas; una falla no reemplaza la última buena. Copias manuales/exportadas siguen política separada.

Fuente: [SQLite Online Backup API](https://sqlite.org/backup.html). Microsoft documenta la opción `StartWhenAvailable` del Programador de tareas para iniciar una tarea después de la hora programada: [TaskSettings.StartWhenAvailable](https://learn.microsoft.com/en-us/windows/win32/taskschd/tasksettings-startwhenavailable).

### Exportación y restauración

Formato versionado de archivo incluye snapshot SQLite, medios, manifiesto, checksums, versión de esquema y metadatos. Cifrado AES-256-GCM con JCE; Argon2id se implementa con `org.bouncycastle:bcprov-jdk18on:1.87`, compatible con Java 21 y bajo la licencia permisiva de Bouncy Castle. El formato actual registra Argon2id con 65 536 KiB, 3 iteraciones y paralelismo 1, además de salt de 16 bytes y nonce de 12 bytes aleatorios. Solicitar la contraseña al exportar y nuevamente al restaurar. Nunca guardar contraseña ni clave derivada; perder la contraseña impide recuperar esa exportación. Verificar autenticidad e integridad criptográfica antes de aceptar la restauración.

Restaurar requiere cerrar backend/escritores, pedir contraseña, descifrar en staging, verificar autenticidad/checksum, validar `integrity_check`, historial/compatibilidad de migraciones, snapshots y medios; crear backup previo completo; preparar directorio final en el mismo volumen; renombrar/sustituir con pasos recuperables y journal de operación. Si se interrumpe, al reinicio detectar journal y volver a versión anterior o completar solo tras revalidación. Registrar BackupHistory sin FK a StoreProfile. Tras restaurar versión anterior, ejecutar solo migraciones Flyway versionadas aprobadas; nunca downgrade automático.

## 7. PDF y distribución

PDF locales: comprobante de pedido, recibo informativo de pago recibido y resumen de entrega/recogida. Son comprobantes comerciales no fiscales. Apache PDFBox 3.0.8 (Apache License 2.0) genera los documentos en el backend Java 21, sin servicio externo; Electron Main valida el PDF y usa el diálogo nativo Save As para guardarlo. No se integra impresión directa ni WhatsApp. Los documentos usan perfil/logo cuando están disponibles, COP entero, fechas de `America/Bogota` y los datos históricos del pedido y pago; no se modifican las transacciones.

V10 añade a Payment el snapshot nullable e inmutable `balance_after_cop`, capturado en la transacción del pago. La migración no hace backfill: los pagos anteriores a V10 conservan NULL y su comprobante declara que el saldo posterior no está disponible en lugar de reconstruirlo desde el pedido actual.

El instalador posterior debe incluir Java Runtime 21 mínimo, personalizado con `jlink` tras validar módulos requeridos por Spring/JDBC; backend se copia a recursos de aplicación, no userData. Node/Vite/Maven permanecen solo en desarrollo. SQLite, imágenes, logo, backups e historial quedan en `%LOCALAPPDATA%` o ubicación de usuario Windows estable, fuera de carpeta instalación. Actualización/reinstalación reemplaza aplicación, no datos; migración ocurre después de backup validado y no se desinstala el directorio de datos.

