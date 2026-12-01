# Backend

API local de negocio de Ranik Store, implementada con Spring Boot 4.2.0 y Java 21. Usa SQLite con Hibernate y Flyway. Electron Main inicia este proceso y entrega por el canal privado de stdin el token técnico de sesión; el backend reserva stdout para anunciar el puerto local.

## Requisitos de desarrollo

- Windows y JDK 21 disponible por `JAVA_HOME` o `PATH`.
- Maven Wrapper en la raíz (`mvnw.cmd`); Maven no necesita instalación aparte.
- Node.js/npm y dependencias del frontend cuando se vaya a empaquetar el JAR con sus archivos estáticos.

## Pruebas del backend

Desde la raíz:

```powershell
.\mvnw.cmd -f backend\pom.xml clean test
```

Ejecuta la suite completa, incluidas pruebas de API, dominio, persistencia, migraciones y módulos comerciales.

## Empaquetar el backend para Electron

Desde la raíz, compila antes el frontend para incluirlo en los recursos estáticos del JAR:

```powershell
npm run frontend:build
npm run backend:package
```

El segundo comando usa el script real del repositorio, `mvnw.cmd -f backend\pom.xml -DskipTests package`. Maven copia `frontend/dist` a `static/`; Spring Boot sirve esos recursos en la ejecución de producción local. Para pruebas no omitas `clean test`.

El JAR forma parte del flujo gestionado por Electron y espera el handshake por stdin; no está diseñado para iniciarse con doble clic. SQLite se crea en `userData` de Electron, no dentro de `backend/`.

Las decisiones funcionales y de arquitectura están en [`../docs/`](../docs/); el detalle de ejecución de Electron está en [`../desktop/README.md`](../desktop/README.md).
