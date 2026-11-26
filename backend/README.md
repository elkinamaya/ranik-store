# Prueba técnica de persistencia

Esta aplicación temporal valida Spring Boot 4.2.0, Java 21, Hibernate, SQLite y Flyway. No implementa funcionalidades comerciales de Ranik Store.

## Requisitos

- JDK 21.
- Maven Wrapper incluido en la raíz del repositorio.

## Ejecución de pruebas

Desde la raíz del repositorio:

```powershell
.\mvnw.cmd "-Duser.home=$env:USERPROFILE" -f backend\pom.xml test
```

La prueba crea una base SQLite temporal, aplica una migración real, persiste y consulta entidades de ejemplo, comprueba restricciones e integridad referencial, provoca un rollback y reinicia el contexto contra el mismo archivo para confirmar que Flyway no repite la migración.

La base de datos de la prueba se crea dentro del directorio temporal de JUnit y se elimina al finalizar el proceso de pruebas.

## Dependencias relevantes

- Spring Boot 4.2.0 y Java 21.
- Spring Data JPA y Flyway mediante starters administrados por Spring Boot.
- Hibernate Community Dialects administrado por Spring Boot.
- SQLite JDBC Xerial 3.54.1.0.

Las versiones exactas quedan fijadas en `pom.xml` y en Maven Wrapper. Esta prueba es un spike técnico; sus entidades no forman parte del modelo comercial.
