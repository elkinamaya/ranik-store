# Integración de escritorio

Electron es el contenedor local de Ranik Store. Su proceso Main inicia Spring Boot, genera el token técnico de sesión, restringe las rutas y operaciones IPC, y carga React mediante preload. La aplicación incluye catálogo, inventario, clientes, pedidos, pagos, reportes, configuración del negocio y comprobantes PDF.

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

## Límites actuales

- El acceso depende de la autenticación de la cuenta Windows; no hay PIN propio.
- Aún no hay runtime Java redistribuible, empaquetado final, firma ni instalador de Windows. El proyecto no debe considerarse listo para distribución.
- El directorio `desktop/` contiene integración y smoke tests, no una app instalable independiente.
