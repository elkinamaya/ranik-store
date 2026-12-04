# Ranik Store

Ranik Store es una aplicación local de escritorio para que el propietario de una tienda de café en Colombia gestione catálogo, inventario, clientes, pedidos, pagos, entregas, reportes y datos del negocio. La operación es local: pedidos, pagos y envíos se registran manualmente; no hay integración con WhatsApp ni pasarela de pago.

## Estado actual

El MVP funcional está implementado en la arquitectura Electron + React/TypeScript/Vite + Spring Boot 4.2.0 y Java 21, con SQLite y Flyway. Incluye catálogo de productos y variantes, movimientos y reservas de inventario, clientes registrados u ocasionales, pedidos, pagos parciales, envíos y recogidas, reportes y CSV, configuración del negocio/logo, comprobantes PDF comerciales no fiscales y copias de seguridad locales con exportación cifrada y restauración.

El acceso a la aplicación depende de la cuenta de Windows del propietario; no existe PIN propio ni autenticación local adicional. El backend local conserva el token técnico de sesión gestionado por Electron. El proyecto puede preparar una distribución Electron empaquetada con Java 21 incluido. El instalador NSIS está configurado, pero la generación final quedó bloqueada en este entorno por `spawn UNKNOWN` de electron-builder al invocar NSIS. El paquete desempaquetado sí pasó smoke tests empaquetados; antes de distribución debe resolverse o completarse el instalador en Windows con permisos y herramientas compatibles. La firma digital está pendiente.

## Requisitos de desarrollo

- Windows 10/11 con sesión de escritorio.
- JDK 21 disponible mediante `JAVA_HOME` o `PATH`.
- Node.js 24.x y npm.
- Conexión a Internet para descargar dependencias la primera vez.
- Maven Wrapper incluido; no es necesario instalar Maven por separado.

## Instalar y ejecutar en desarrollo

Desde la raíz del repositorio, en PowerShell:

```powershell
npm install
npm run desktop:dev
```

`desktop:dev` empaqueta el backend, inicia Spring Boot como proceso hijo y carga React desde el servidor Vite que Electron inicia en `127.0.0.1`.

## Compilar y ejecutar en producción local

```powershell
npm run frontend:build
npm run backend:package
npm run desktop:production
```

`desktop:production` vuelve a compilar el frontend y el backend, incorpora los estáticos al JAR y abre Electron cargando la interfaz desde Spring Boot local. Es una ejecución de producción local para validación; **no crea un instalador**.

## Empaquetar para Windows

```powershell
npm run desktop:prepare
npm run desktop:pack
npm run desktop:dist
```

`desktop:prepare` genera el frontend, el JAR y un runtime Java 21 reducido con `jlink`.
`desktop:pack` genera una distribución portable desempaquetada para pruebas.
`desktop:dist` intenta generar el instalador NSIS en `dist-installer/`.
El instalador es por usuario, crea accesos directos y no elimina `userData`; no incluye actualización automática ni firma digital.

## Pruebas

```powershell
npm run frontend:build
.\mvnw.cmd -f backend\pom.xml clean test
npm run test:desktop
```

La suite Maven ejecuta las pruebas del backend. El smoke test de escritorio construye frontend/backend y prueba Electron en desarrollo y producción local, además de casos de integración y cierre.

## Estructura y documentación

- `frontend/`: aplicación React, estilos y configuración Vite.
- `backend/`: aplicación Spring Boot, API, persistencia, migraciones Flyway y pruebas.
- `desktop/`: proceso principal/preload de Electron y smoke tests.
- `docs/`: decisiones funcionales y técnicas.

En `docs/`, `01-identidad-visual.md` define la interfaz; `02-modulos-funcionales.md` y `05-alcance-mvp.md` describen funciones y límites; `03-modelo-dominio.md` documenta entidades e invariantes; `04-arquitectura-funcional.md` explica módulos y límites técnicos; `06-decisiones-tecnicas.md` recoge decisiones de implementación. La base, los medios y las copias locales se guardan en la carpeta persistente de datos de Electron, fuera de los archivos instalados. Consulta también [README de backend](backend/README.md) y [README de Electron](desktop/README.md).
