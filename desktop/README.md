# Integración de escritorio

Electron es el contenedor local de Ranik Store. Su proceso Main inicia Spring Boot, genera el token técnico de sesión, restringe las rutas y operaciones IPC, y carga React mediante preload. La aplicación incluye catálogo, inventario, clientes, pedidos, pagos, reportes, configuración del negocio, comprobantes PDF y copias/restauración locales.
La ventana se abre maximizada con barra de título y controles normales; no utiliza modo kiosk ni pantalla completa.

## Requisitos

- Windows 10/11 con sesión de escritorio activa.
- Node.js 24.x/npm y JDK 21 para desarrollo.
- Instala las dependencias desde la raíz con `npm install`; las versiones de Electron/React/Vite/TypeScript están fijadas en los manifiestos y `package-lock.json`.

## Desarrollo

```powershell
npm install
npm run desktop:dev
```

El script empaqueta el backend y abre Electron. Electron inicia Vite mediante su API programática y sirve React desde `127.0.0.1`; Spring Boot también usa un puerto loopback dinámico.

## Producción local

```powershell
npm run desktop:production
```

El script construye frontend y backend, incorpora `frontend/dist` al JAR, e inicia Electron cargando la interfaz desde Spring Boot. Es una ejecución local de producción, no genera instalador ni runtime Java empaquetado.

## Protocolo de control

Electron inicia `java -jar` como proceso hijo con stdin, stdout y stderr conectados a pipes privadas del proceso. Envía `SESSION <token aleatorio>` por stdin; el token no aparece en argumentos, variables de entorno, archivos ni renderer. Spring reserva stdout para el mensaje de control `READY <puerto>` y envía todos los logs a stderr. El endpoint `/actuator/health` y `/api/desktop/ping` exigen el header `X-Ranik-Session`.

React recibe operaciones limitadas mediante preload y `contextBridge`, incluidas solicitudes API permitidas y exportaciones específicas CSV/PDF. Electron Main valida origen/frame y agrega el token a solicitudes locales. No expone Node, `ipcRenderer`, rutas locales, el puerto ni el token al renderer.

La copia/exportación/restauración usa IPC específico y diálogos nativos. Los archivos cifrados se transfieren en streaming entre Main y Spring; el renderer no recibe rutas locales ni acceso genérico al sistema de archivos. Durante una restauración Main detiene el backend, sustituye base y medios con un journal local, reinicia Spring y revierte al estado anterior ante un fallo detectado. El puerto del backend se conserva durante el reinicio para mantener el origen de la interfaz de producción.

En Windows, Electron registra o actualiza una tarea diaria del Programador de tareas para la cuenta interactiva actual y privilegio mínimo. La tarea ejecuta el modo Java `--ranik.maintenance-backup` sin interfaz ni API REST; no guarda la contraseña y se ejecuta cuando esa cuenta tiene una sesión iniciada. Windows puede iniciar una ejecución omitida cuando vuelve a estar disponible. Electron consulta la tarea registrada antes de mostrarla como programada. Los fallos de programación se guardan en `diagnostics.log` y los de ejecución en `automatic-backup.log`, ambos en los datos locales de la aplicación. El registro y el runtime empaquetado deben probarse antes de distribución final.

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

Desde la raíz, el runner construye frontend y backend y prueba Electron en desarrollo y producción local, cambio entre tipos de Reportes, la entrada de inventario desde la interfaz, exportación PDF, Java no disponible y cierre del backend. Requiere Windows con sesión de escritorio activa.

## Empaquetado reproducible

```powershell
npm run desktop:prepare
npm run desktop:pack
npm run desktop:dist
```

`desktop:prepare` crea `frontend/dist`, el JAR de Spring Boot y `desktop/runtime` mediante `jlink`.
El runtime seleccionado requiere un JDK 21 completo en la máquina de construcción; el usuario final no debe instalar Java.
Electron Builder coloca el JAR en `resources/backend/ranik-backend.jar` y el runtime en `resources/runtime/`.
Los datos siguen en `app.getPath("userData")`, fuera de `Program Files` y de la carpeta de instalación.

El paquete desempaquetado puede probarse con:

```powershell
.\"dist-installer\\win-unpacked\\Ranik Store.exe" --smoke-test
```

## Límites actuales

- El acceso depende de la autenticación de la cuenta Windows; no hay PIN propio.
- La distribución usa un runtime Java 21 reducido generado con `jlink`; la ejecución normal empaquetada fue probada con este runtime.
- Electron Builder genera una aplicación `win-unpacked` y tiene configurado NSIS. En el entorno actual, el cierre de NSIS falla con `spawn UNKNOWN`, por lo que no debe afirmarse que existe un instalador final generado.
- No existe icono personalizado; Electron Builder utiliza el icono predeterminado.
- No existe certificado de firma; la distribución no está firmada.
- `deleteAppDataOnUninstall` está deshabilitado para conservar los datos persistentes de `userData`.
