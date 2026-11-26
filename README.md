# Ranik Store

Aplicación local de escritorio para administrar una pequeña tienda de café en Colombia.

## Fase actual

El repositorio valida la persistencia con Spring Boot 4.2.0, Java 21, Hibernate, SQLite y Flyway, y la integración de escritorio con Electron, React, TypeScript y Vite. Esta fase no incluye funciones comerciales.

## Requisitos de desarrollo

- Windows 10/11.
- JDK 21.
- Node.js 24 LTS y npm.
- Maven Wrapper incluido en el repositorio.

## Inicio de desarrollo

Desde la raíz del repositorio, en PowerShell:

```powershell
npm.cmd install
npm.cmd run desktop:dev
```

El comando prepara el backend con Maven Wrapper, y Electron inicia Spring Boot como proceso hijo. En desarrollo, Electron inicia Vite en un puerto loopback dinámico.

## Construir y ejecutar la variante de producción local

```powershell
npm.cmd run desktop:production
```

Este comando compila React, incorpora sus archivos estáticos en el JAR de Spring Boot y abre Electron cargando la interfaz desde el backend local.

## Pruebas de escritorio

```powershell
npm.cmd run test:desktop
```

La prueba automatizada cubre los modos de desarrollo y producción, la llamada de React al endpoint de prueba, el backend no disponible, el cierre ordenado y la terminación del backend cuando Electron termina abruptamente.

## Documentación

- [Persistencia con SQLite](backend/README.md)
- [Integración de escritorio](desktop/README.md)

Esta fase no genera instalador. La base SQLite se mantiene en la carpeta `userData` de Electron, fuera de la carpeta de instalación. El runtime Java y el instalador se definirán en una etapa posterior.
