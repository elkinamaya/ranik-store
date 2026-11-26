# Backend de validación técnica

Este módulo valida Spring Boot 4.2.0, Java 21, Hibernate, SQLite, Flyway y la integración local de escritorio. No implementa funcionalidades comerciales.

## Requisitos

- JDK 21.
- Maven Wrapper de la raíz del repositorio.

## Pruebas de persistencia

Desde la raíz, en PowerShell:

```powershell
.\mvnw.cmd "-Duser.home=$env:USERPROFILE" -f backend\pom.xml test
```

La prueba usa una base temporal, aplica una migración real, persiste y consulta entidades de ejemplo, comprueba claves foráneas y restricciones, provoca un rollback y reinicia Spring contra el mismo archivo para verificar que Flyway no repite la migración.

## Empaquetar el backend para escritorio

Primero compila React desde la raíz:

```powershell
npm.cmd run frontend:build
.\mvnw.cmd "-Duser.home=$env:USERPROFILE" -f backend\pom.xml -DskipTests package
```

Maven copia `frontend/dist` a `static/` dentro del JAR. Spring Boot sirve esos recursos en modo producción y ofrece los endpoints de health check y prueba REST usados por Electron.

El JAR espera un handshake de Electron por stdin, informa el puerto dinámico mediante stdout reservado para control y escribe los logs en stderr. No debe iniciarse manualmente con doble clic.

## Versiones principales

- Java 21.
- Spring Boot 4.2.0.
- Hibernate ORM y Community Dialects 7.4.15.Final, gestionados por Spring Boot.
- SQLite JDBC Xerial 3.54.1.0.
- Flyway 12.11.0, gestionado por Spring Boot.
