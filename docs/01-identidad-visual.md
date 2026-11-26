# Identidad visual de Ranik Store

## Dirección visual

La interfaz debe sentirse cálida y profesional, con referencias sutiles al café. El fondo claro y el espacio libre mantienen la lectura cómoda durante jornadas largas. El marrón funciona como color de marca, navegación y acciones principales; no debe cubrir grandes áreas de contenido.

## Paleta y usos

| Color | Código | Uso propuesto |
|---|---|---|
| Café espresso | `#3B2418` | Texto principal de alto contraste, títulos, iconos seleccionados y navegación activa. |
| Café tostado | `#6F4E37` | Encabezados secundarios, navegación, botones secundarios y bordes enfatizados. |
| Caramelo | `#A47148` | Acentos, ilustraciones y detalles de marca; no se usa para texto normal sobre crema o marfil porque no cumple contraste WCAG AA. |
| Caramelo oscuro | `#8B5E34` | Alternativa para enlaces y texto pequeño sobre crema/marfil cuando se necesite el acento cálido con contraste suficiente. |
| Beige | `#D8C3A5` | Separadores, bordes, superficies secundarias y gráficos; no usar como texto sobre crema. |
| Crema | `#F6F0E6` | Fondo de la aplicación y superficies de navegación. |
| Marfil | `#FCFAF6` | Tarjetas, formularios y paneles de lectura. |

Los estados semánticos (correcto, advertencia, error e información) usarán tonos accesibles de verde, ámbar, rojo y azul, siempre acompañados por texto o iconos; el color no será la única señal. Texto normal y controles deberán cumplir contraste WCAG AA. El foco de teclado será visible. La interfaz no dependerá del color caramelo claro para identificar acciones o enlaces.

## Tipografía

- **Inter** para interfaz, tablas, formularios y cifras: legible en tamaños pequeños y densidades de escritorio.
- **Lora** opcional solo para el nombre de marca o una frase editorial breve. No se usará para datos operativos.
- Si se distribuyen fuentes con la aplicación, se incluirán localmente; la interfaz no dependerá de una descarga de Internet. Como alternativa inicial se usarán fuentes del sistema equivalentes.
- Cifras monetarias alineadas a la derecha y con separadores de miles según configuración `es-CO`; el modelo conserva COP entero.

## Componentes y patrones

### Botones

- Primario espresso con texto marfil; una acción principal por pantalla cuando sea posible.
- Secundario claro con borde café tostado.
- Terciario como texto o icono para acciones de bajo énfasis.
- Destructivas en rojo semántico y con confirmación cuando afecten pedidos, pagos o inventario.
- Estados hover, focus, disabled y loading consistentes; botones con icono también llevan etiqueta accesible.

### Formularios

- Etiquetas persistentes sobre el campo; no usar placeholder como única etiqueta.
- Ayuda y error junto al campo, validación al enviar y validación en vivo solo cuando ayude.
- Campos monetarios muestran COP pero aceptan y envían enteros; cantidades muestran unidades.
- Formularios extensos se agrupan por secciones y conservan cambios ante errores de validación.
- Confirmaciones específicas para cambios irreversibles; prevenir doble envío mientras una operación está en curso.

### Tablas

- Encabezado claro, filas con altura cómoda, alineación numérica a la derecha y acciones por fila discretas.
- Búsqueda/filtros arriba; orden y paginación previsibles. El estado vacío explica cómo crear el primer registro.
- En pantallas estrechas, tabla con desplazamiento horizontal o vista de filas compacta; no truncar datos necesarios para decidir.
- Estados como texto más distintivo visual, nunca solo un punto de color.

### Tarjetas

- Fondo marfil, borde beige sutil, radio moderado y sombra casi imperceptible.
- KPI con etiqueta, cifra, periodo y, si corresponde, comparación. No mezclar ventas registradas con efectivo recibido.
- Evitar tarjetas anidadas y mosaicos densos.

## Navegación lateral

Barra fija a la izquierda en escritorio amplio, fondo crema y marca en espresso. Secciones del MVP: Resumen, Ventas (Pedidos, Pagos, Envíos), Catálogo (Productos, Inventario), Clientes, Reportes, y al pie Configuración y Copias de seguridad. La ruta actual se marca con fondo tostado claro, texto espresso y una señal no dependiente solo del color. Promociones y devoluciones no aparecen en la navegación inicial; se podrán incorporar en una fase futura.

En anchos menores la barra se contrae a iconos con tooltip y botón accesible para expandir; en ventanas estrechas se convierte en panel desplegable. El usuario puede identificar la sección activa sin abrir el menú.

## Dashboard

1. Encabezado con saludo, fecha local y acceso rápido a “Nuevo pedido”.
2. Franja de indicadores: pedidos del periodo, ventas ordenadas, pagos efectivamente recibidos y saldo pendiente.
3. Área principal con gráfico sencillo de pedidos/ventas por día y lista de pedidos recientes.
4. Columna o franja de atención: pedidos por preparar, envíos pendientes, pagos parciales y productos bajo mínimo.
5. Enlaces rápidos a alta de producto, ajuste de inventario y respaldo manual.

El rango temporal y su definición se muestran en pantalla. Un reporte de ventas por fecha de pedido no se etiqueta como recaudo por fecha de pago.

## Adaptación a resoluciones

- A 1440 px o más: navegación expandida, contenido en dos columnas cuando sea útil.
- Entre 1024 y 1439 px: navegación contraída y paneles apilables.
- Menos de 1024 px: menú lateral desplegable, formularios en una columna y tablas compactas con desplazamiento.
- La ventana no debe depender de una resolución única; paneles pueden desplazarse y los diálogos respetan el área visible. Se probará al menos en 1366×768 y 1920×1080, con zoom del sistema habitual de Windows.

## Componentes reutilizables

`AppShell`, `Sidebar`, `TopBar`, `PageHeader`, `Button`, `IconButton`, `TextField`, `MoneyField`, `SelectField`, `DateField`, `FormSection`, `StatusBadge`, `DataTable`, `SearchFilterBar`, `EmptyState`, `ConfirmDialog`, `Toast`, `Pagination`, `KpiCard`, `LoadingState` y `ErrorState`. Cada componente tendrá foco visible, estados de carga/error y etiquetas accesibles.

