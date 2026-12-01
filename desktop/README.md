# Integración de escritorio

Esta prueba integra Electron, React/TypeScript/Vite y Spring Boot en Windows. Incluye la configuración del perfil del negocio; aún no implementa otras funciones de clientes, catálogo, inventario, pedidos ni pagos, y no produce un instalador.

## Versiones

- Electron 45.5.0.
- React y React DOM 19.3.1.
- Vite 8.4.0 y `@vitejs/plugin-react` 6.3.0.
- TypeScript 5.9.3.
- Node.js 24.x para desarrollo; Electron trae su propio Node para la app.
- Backend Spring Boot 4.2.0 y Java 21; SQLite, Hibernate y Flyway permanecen en las versiones validadas en la Prueba 1.

Las versiones npm están fijadas en los manifiestos y en `package-lock.json`.

## Desarrollo

```powershell
npm.cmd install
npm.cmd run desktop:dev
```

Electron inicia el JAR del backend y crea Vite mediante su API programática. Vite y Spring Boot enlazan únicamente a `127.0.0.1`; cada uno recibe su puerto dinámico. Electron carga la interfaz desde Vite después de que Spring anuncie su puerto y pase el health check.

## Producción local

```powershell
npm.cmd run desktop:production
```

Vite compila React y Maven incorpora `frontend/dist` en `static/` dentro del JAR. Electron inicia el mismo backend local y carga la interfaz desde Spring Boot. Este comando no crea un instalador.

## Protocolo de control

Electron inicia `java -jar` como proceso hijo con stdin, stdout y stderr conectados a pipes privadas del proceso. Envía `SESSION <token aleatorio>` por stdin; el token no aparece en argumentos, variables de entorno, archivos ni renderer. Spring reserva stdout para el mensaje de control `READY <puerto>` y envía todos los logs a stderr. El endpoint `/actuator/health` y `/api/desktop/ping` exigen el header `X-Ranik-Session`.

React solo recibe operaciones tipadas mediante preload y `contextBridge`. Electron Main valida el frame/origen, selecciona y valida el logo desde un diálogo nativo y agrega el token a las solicitudes locales. No expone Node, `ipcRenderer`, rutas locales, el puerto ni el token al renderer.

Al cerrar normalmente, Electron envía `SHUTDOWN` por stdin y espera la terminación de Spring. Si Electron termina abruptamente, Spring detecta EOF en stdin y cierra el contexto. Si el cierre no concluye a tiempo, Electron aplica un límite y finaliza el proceso hijo.

## Seguridad de la ventana

- `contextIsolation`, `sandbox` y `webSecurity` habilitados.
- `nodeIntegration` desactivado.
- Preload con operaciones explícitas y limitadas.
- Sin pantalla de autenticación propia; el acceso depende de la cuenta Windows del propietario.
- Navegación y ventanas emergentes bloqueadas fuera del origen esperado.
- El backend exige token de sesión para `/api/**` y `/actuator/**`.
- No se habilita CORS general ni se envían solicitudes API directamente desde el renderer.

## Pruebas

```powershell
npm.cmd run test:desktop
```

El runner prueba Vite en desarrollo, React servido desde Spring en producción, la comunicación por preload/IPC con el endpoint REST, Java no disponible, cierre ordenado y muerte abrupta de Electron con verificación de que Java termina. La prueba requiere Windows con sesión de escritorio activa.

## Limitaciones de esta fase

- En desarrollo se requiere Java 21 instalado y disponible por `JAVA_HOME` o `PATH`.
- Aún no se incluye runtime Java, empaquetado, firma ni instalador.
- El cierre por EOF funciona mientras el sistema operativo cierre las pipes al terminar Electron; se verifica con la prueba de cierre abrupto.
- La API de prueba es local y no representa endpoints del dominio.
