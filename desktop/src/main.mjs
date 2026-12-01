import { app, BrowserWindow, dialog, ipcMain } from 'electron';
import { randomBytes } from 'node:crypto';
import { spawn } from 'node:child_process';
import { existsSync, mkdirSync } from 'node:fs';
import { readFile, stat, unlink, writeFile } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const sourceDirectory = path.dirname(fileURLToPath(import.meta.url));
const projectRoot = path.resolve(sourceDirectory, '../..');
const isSmokeTest = process.argv.includes('--smoke-test');
const isSmokeHold = process.argv.includes('--smoke-test-hold');
const expectsJavaFailure = process.argv.includes('--smoke-test-java-unavailable');
const isProductionMode = app.isPackaged || process.argv.includes('--production');
const inventoryVariantPath = /^\/api\/inventory\/variants\/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;
const inventoryMovementsPath = /^\/api\/inventory\/variants\/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\/movements$/;
const customerPath = /^\/api\/customers\/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;
const customerStatusPath = /^\/api\/customers\/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\/status$/;
const orderPath = /^\/api\/orders\/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;
const orderActionPath = /^\/api\/orders\/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\/(confirm|cancel|preparation|ready-for-shipment)$/;
const shipmentPath = /^\/api\/shipments\/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;
const shipmentActionPath = /^\/api\/shipments\/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\/(ready-for-pickup|dispatch|deliver|pickup|incident|resume)$/;
const orderPaymentsPath = /^\/api\/orders\/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\/payments$/;
const paymentPath = /^\/api\/payments\/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;
const paymentVoidPath = /^\/api\/payments\/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\/void$/;
const reportPaths = new Set([
  '/api/dashboard',
  '/api/reports/sales',
  '/api/reports/receipts',
  '/api/reports/receivables',
  '/api/reports/inventory',
]);
const storeLogoMaxBytes = 2 * 1024 * 1024;

let backendProcess;
let backendPort;
let sessionToken;
let viteServer;
let mainWindow;
let rendererOrigin;
let startupComplete = false;
let stopping = false;
let allowQuit = false;
let shutdownPromise;
let backendStderr = '';

function printSmokeResult(name, value) {
  if (isSmokeTest) process.stdout.write(`${name}=${value}\n`);
}

function javaExecutable() {
  if (expectsJavaFailure) return path.join(projectRoot, 'target', 'missing-java-for-smoke-test.exe');

  if (app.isPackaged) {
    const bundled = path.join(process.resourcesPath, 'runtime', 'bin', 'java.exe');
    if (existsSync(bundled)) return bundled;
    throw new Error('No se encontró el runtime Java incluido en la distribución.');
  }

  if (process.env.JAVA_HOME) {
    const java = path.join(process.env.JAVA_HOME, 'bin', process.platform === 'win32' ? 'java.exe' : 'java');
    if (existsSync(java)) return java;
  }
  return process.platform === 'win32' ? 'java.exe' : 'java';
}

function backendJar() {
  if (app.isPackaged) return path.join(process.resourcesPath, 'backend', 'ranik-backend.jar');
  return path.join(projectRoot, 'backend', 'target', 'ranik-persistence-spike-0.1.0-SNAPSHOT.jar');
}

function applicationDataDirectory() {
  const directory = isSmokeTest
    ? path.join(app.getPath('temp'), 'ranik-store-desktop-smoke')
    : app.getPath('userData');
  mkdirSync(directory, { recursive: true });
  return directory;
}

function databaseUrl() {
  const databasePath = path.join(applicationDataDirectory(), 'ranik-store.db').replaceAll('\\', '/');
  return `jdbc:sqlite:${databasePath}`;
}

function waitForExit(child, timeoutMs) {
  if (child.exitCode !== null || child.signalCode !== null) return Promise.resolve(true);

  return new Promise((resolve) => {
    const timer = setTimeout(() => finish(false), timeoutMs);
    const onExit = () => finish(true);
    const finish = (exited) => {
      clearTimeout(timer);
      child.off('exit', onExit);
      resolve(exited);
    };
    child.once('exit', onExit);
  });
}

async function startBackend() {
  const jar = backendJar();
  if (!existsSync(jar)) {
    throw new Error('No se encontró el JAR del backend. Ejecuta primero el comando de inicio documentado.');
  }

  sessionToken = randomBytes(32).toString('base64url');
  const child = spawn(javaExecutable(), [
    '-jar', jar,
    `--spring.datasource.url=${databaseUrl()}`,
    '--spring.datasource.driver-class-name=org.sqlite.JDBC',
    `--ranik.store-profile.media-directory=${path.join(applicationDataDirectory(), 'store-media')}`,
  ], {
    cwd: projectRoot,
    windowsHide: true,
    stdio: ['pipe', 'pipe', 'pipe'],
  });
  backendProcess = child;

  const ready = new Promise((resolve, reject) => {
    let output = '';
    let settled = false;
    const timeout = setTimeout(() => fail(new Error('Spring Boot no anunció un puerto a tiempo.')), 30000);

    function finish(callback, value) {
      if (settled) return;
      settled = true;
      clearTimeout(timeout);
      callback(value);
    }

    function fail(error) {
      finish(reject, error);
    }

    child.once('error', (error) => fail(new Error(`No se pudo iniciar Java: ${error.message}`)));
    child.once('exit', (code, signal) => {
      if (!settled) fail(new Error(`Spring Boot terminó antes de estar listo (código ${code ?? signal}).`));
      if (startupComplete && !stopping) {
        dialog.showErrorBox('Ranik Store', 'El backend Spring Boot terminó inesperadamente. Cierra y vuelve a abrir la aplicación.');
        void requestApplicationQuit();
      }
    });

    child.stdout.setEncoding('utf8');
    child.stdout.on('data', (chunk) => {
      output += chunk;
      const lines = output.split(/\r?\n/);
      output = lines.pop() ?? '';
      for (const line of lines) {
        const match = /^READY ([1-9][0-9]{0,4})$/.exec(line.trim());
        if (!match) {
          fail(new Error('El backend envió un mensaje inválido por el canal de control.'));
          return;
        }
        const port = Number(match[1]);
        if (port < 1 || port > 65535) {
          fail(new Error('El backend anunció un puerto inválido.'));
          return;
        }
        finish(resolve, port);
      }
    });

    child.stderr.setEncoding('utf8');
    child.stderr.on('data', (chunk) => {
      backendStderr = (backendStderr + chunk).slice(-12000);
      process.stderr.write(`[Spring Boot] ${chunk}`);
    });

    child.stdin.on('error', () => {
      // El evento exit/error del proceso contiene el diagnóstico principal.
    });
    child.stdin.write(`SESSION ${sessionToken}\n`, 'utf8', (error) => {
      if (error) fail(new Error(`No se pudo completar el handshake local: ${error.message}`));
    });
  });

  backendPort = await ready;
  await waitForBackendHealth();
  startupComplete = true;
  return child;
}

async function backendRequest(pathname, timeoutMs = 2500) {
  const response = await fetch(`http://127.0.0.1:${backendPort}${pathname}`, {
    headers: { 'X-Ranik-Session': sessionToken },
    signal: AbortSignal.timeout(timeoutMs),
  });
  return response;
}

async function waitForBackendHealth() {
  const deadline = Date.now() + 20000;
  let lastError;

  while (Date.now() < deadline) {
    if (backendProcess.exitCode !== null || backendProcess.signalCode !== null) {
      throw new Error('Spring Boot terminó durante el health check.');
    }

    try {
      const response = await backendRequest('/actuator/health');
      if (response.ok) {
        const health = await response.json();
        if (health.status === 'UP') return;
      }
      lastError = new Error(`Health check devolvió HTTP ${response.status}.`);
    } catch (error) {
      lastError = error;
    }
    await new Promise((resolve) => setTimeout(resolve, 250));
  }

  const detail = lastError instanceof Error ? lastError.message : 'sin respuesta';
  throw new Error(`Spring Boot no superó el health check: ${detail}${backendStderr ? `\n${backendStderr}` : ''}`);
}

async function createDevelopmentServer() {
  const { createServer: createViteServer } = await import('vite');
  viteServer = await createViteServer({
    configFile: path.join(projectRoot, 'frontend', 'vite.config.ts'),
    root: path.join(projectRoot, 'frontend'),
    logLevel: 'error',
    server: { host: '127.0.0.1', port: 0, strictPort: false },
  });
  await viteServer.listen();

  const address = viteServer.httpServer?.address();
  if (!address || typeof address === 'string') throw new Error('Vite no informó un puerto local.');
  return `http://127.0.0.1:${address.port}/`;
}

function registerIpcHandlers() {
  function assertTrustedFrame(event) {
    const frame = event.senderFrame;
    if (!frame || frame.parent !== null || new URL(frame.url).origin !== rendererOrigin) {
      throw new Error('Origen de renderer no autorizado.');
    }
  }

  ipcMain.handle('ranik:ping', async (event) => {
    assertTrustedFrame(event);
    try {
      const response = await backendRequest('/api/desktop/ping');
      if (!response.ok) return { ok: false, message: 'Spring Boot rechazó la solicitud de prueba.' };
      const result = await response.json();
      return { ok: result.status === 'ok', message: result.message };
    } catch {
      return { ok: false, message: 'No se pudo contactar el servicio local.' };
    }
  });

  ipcMain.handle('ranik:select-store-logo', async (event) => {
    assertTrustedFrame(event);
    const selection = await dialog.showOpenDialog(mainWindow, {
      title: 'Seleccionar logo del negocio',
      properties: ['openFile'],
      filters: [{ name: 'Imágenes PNG o JPEG', extensions: ['png', 'jpg', 'jpeg'] }],
    });
    if (selection.canceled || selection.filePaths.length !== 1) return { uploaded: false };

    const selectedFile = selection.filePaths[0];
    const fileInfo = await stat(selectedFile);
    if (!fileInfo.isFile() || fileInfo.size < 1 || fileInfo.size > storeLogoMaxBytes) {
      throw new Error('El logo debe ser una imagen de hasta 2 MB.');
    }
    const bytes = await readFile(selectedFile);
    if (bytes.length > storeLogoMaxBytes) throw new Error('El logo debe ser una imagen de hasta 2 MB.');
    const contentType = storeLogoContentType(bytes);
    if (!contentType) throw new Error('Selecciona una imagen PNG o JPEG válida.');

    const response = await fetch(`http://127.0.0.1:${backendPort}/api/store-profile/logo`, {
      method: 'PUT',
      headers: { 'X-Ranik-Session': sessionToken, 'Content-Type': contentType },
      body: bytes,
      signal: AbortSignal.timeout(10000),
    });
    if (!response.ok) throw new Error('El servicio local no pudo guardar el logo seleccionado.');
    return { uploaded: true };
  });

  ipcMain.handle('ranik:get-store-logo', async (event) => {
    assertTrustedFrame(event);
    const response = await fetch(`http://127.0.0.1:${backendPort}/api/store-profile/logo`, {
      headers: { 'X-Ranik-Session': sessionToken },
      signal: AbortSignal.timeout(5000),
    });
    if (response.status === 404) return null;
    if (!response.ok) throw new Error('No fue posible consultar el logo del negocio.');

    const contentType = response.headers.get('content-type')?.split(';', 1)[0];
    if (contentType !== 'image/png' && contentType !== 'image/jpeg') {
      throw new Error('El servicio local devolvió un formato de logo no permitido.');
    }
    const bytes = Buffer.from(await response.arrayBuffer());
    if (bytes.length < 1 || bytes.length > storeLogoMaxBytes
        || storeLogoContentType(bytes) !== contentType) {
      throw new Error('El servicio local devolvió un logo no válido.');
    }
    return `data:${contentType};base64,${bytes.toString('base64')}`;
  });

  ipcMain.handle('ranik:api-request', async (event, request) => {
    assertTrustedFrame(event);
    if (!request || typeof request !== 'object' || Array.isArray(request)) {
      throw new Error('Solicitud local inválida.');
    }

    const { path: requestPath, method, body } = request;
    if (typeof requestPath !== 'string' || !requestPath.startsWith('/')
        || requestPath.startsWith('//') || requestPath.includes('\\')) {
      throw new Error('Ruta de API no permitida.');
    }
    if (!['GET', 'POST', 'PUT', 'PATCH'].includes(method)) {
      throw new Error('Método de API no permitido.');
    }

    const target = new URL(requestPath, `http://127.0.0.1:${backendPort}`);
    const isCatalogRoute = target.pathname === '/api/catalog' || target.pathname.startsWith('/api/catalog/');
    const isInventoryReadRoute = target.pathname === '/api/inventory'
      || inventoryVariantPath.test(target.pathname);
    const isInventoryMovementsRoute = inventoryMovementsPath.test(target.pathname);
    const isAllowedInventoryRequest = (isInventoryReadRoute && method === 'GET')
      || (isInventoryMovementsRoute && (method === 'GET' || method === 'POST'));
    const isCustomerCollection = target.pathname === '/api/customers';
    const isAllowedCustomerRequest = (isCustomerCollection && (method === 'GET' || method === 'POST'))
      || (customerPath.test(target.pathname) && (method === 'GET' || method === 'PUT'))
      || (customerStatusPath.test(target.pathname) && method === 'PATCH');
    const isOrderCollection = target.pathname === '/api/orders';
    const isOrderVariantCollection = target.pathname === '/api/orders/variants';
    const isAllowedOrderRequest = (isOrderCollection && method === 'GET')
      || (isOrderCollection && method === 'POST')
      || (isOrderVariantCollection && method === 'GET')
      || (orderPath.test(target.pathname) && (method === 'GET' || method === 'PUT'))
      || (orderActionPath.test(target.pathname) && method === 'POST');
    const isAllowedShipmentRequest = (shipmentPath.test(target.pathname) && method === 'GET')
      || (shipmentActionPath.test(target.pathname) && method === 'POST');
    const isAllowedPaymentRequest = (orderPaymentsPath.test(target.pathname)
        && (method === 'GET' || method === 'POST'))
      || (paymentPath.test(target.pathname) && method === 'GET')
      || (paymentVoidPath.test(target.pathname) && method === 'POST');
    const isAllowedReportRequest = reportPaths.has(target.pathname) && method === 'GET';
    const isAllowedStoreProfileRequest = target.pathname === '/api/store-profile'
      && (method === 'GET' || method === 'PUT');

    if (target.origin !== `http://127.0.0.1:${backendPort}`
        || (!isCatalogRoute && !isAllowedInventoryRequest && !isAllowedCustomerRequest
          && !isAllowedOrderRequest && !isAllowedShipmentRequest && !isAllowedPaymentRequest
          && !isAllowedReportRequest && !isAllowedStoreProfileRequest)) {
      throw new Error('Ruta de API no permitida.');
    }

    const headers = { 'X-Ranik-Session': sessionToken };
    const options = { method, headers, signal: AbortSignal.timeout(10000) };
    if (body !== undefined) {
      if (method === 'GET') throw new Error('GET no admite cuerpo.');
      const serializedBody = JSON.stringify(body);
      if (serializedBody === undefined || Buffer.byteLength(serializedBody, 'utf8') > 512 * 1024) {
        throw new Error('El cuerpo de la solicitud no es válido o supera el límite permitido.');
      }
      headers['Content-Type'] = 'application/json';
      options.body = serializedBody;
    }

    const response = await fetch(target, options);
    const responseBody = await response.text();
    if (Buffer.byteLength(responseBody, 'utf8') > 1024 * 1024) {
      throw new Error('La respuesta del servicio local excede el límite permitido.');
    }
    return { status: response.status, body: responseBody };
  });

  ipcMain.handle('ranik:export-report-csv', async (event, request) => {
    assertTrustedFrame(event);
    if (!request || typeof request !== 'object' || Array.isArray(request)) {
      throw new Error('Solicitud de exportación inválida.');
    }

    const { fileName, csv } = request;
    const validName = typeof fileName === 'string'
      && (/^ranik-(sales|receipts|receivables)-\d{4}-\d{2}-\d{2}-\d{4}-\d{2}-\d{2}\.csv$/.test(fileName)
        || /^ranik-inventory-\d{4}-\d{2}-\d{2}\.csv$/.test(fileName));
    if (!validName || typeof csv !== 'string' || !csv.startsWith('\uFEFF')
        || Buffer.byteLength(csv, 'utf8') > 5 * 1024 * 1024) {
      throw new Error('El archivo CSV solicitado no es válido o supera el límite permitido.');
    }

    if (isSmokeTest) {
      const smokePath = path.join(app.getPath('temp'), 'ranik-store-desktop-smoke', 'report-export-probe.csv');
      let writtenCsv;
      try {
        await writeFile(smokePath, csv, { encoding: 'utf8' });
        writtenCsv = await readFile(smokePath, 'utf8');
      } finally {
        if (existsSync(smokePath)) await unlink(smokePath);
      }
      if (writtenCsv !== csv) throw new Error('El contenido CSV de prueba no se conservó correctamente.');
      if (fileName.startsWith('ranik-sales-')
          && (!writtenCsv.includes('Reporte de ventas') || !writtenCsv.includes('Total vendido'))) {
        throw new Error('El CSV de ventas no contiene los encabezados esperados.');
      }
      return { saved: true };
    }

    const { canceled, filePath } = await dialog.showSaveDialog(mainWindow, {
      title: 'Guardar reporte CSV',
      defaultPath: path.join(app.getPath('documents'), fileName),
      filters: [{ name: 'Archivo CSV', extensions: ['csv'] }],
    });
    if (canceled || !filePath) return { saved: false };
    await writeFile(filePath, csv, { encoding: 'utf8' });
    return { saved: true };
  });
}

function storeLogoContentType(bytes) {
  if (bytes.length >= 8
      && bytes[0] === 0x89
      && bytes[1] === 0x50
      && bytes[2] === 0x4e
      && bytes[3] === 0x47
      && bytes[4] === 0x0d
      && bytes[5] === 0x0a
      && bytes[6] === 0x1a
      && bytes[7] === 0x0a) return 'image/png';
  if (bytes.length >= 3 && bytes[0] === 0xff && bytes[1] === 0xd8 && bytes[2] === 0xff) {
    return 'image/jpeg';
  }
  return null;
}

async function createMainWindow(rendererUrl) {
  rendererOrigin = new URL(rendererUrl).origin;
  mainWindow = new BrowserWindow({
    width: 900,
    height: 640,
    minWidth: 640,
    minHeight: 480,
    show: false,
    backgroundColor: '#f4f1eb',
    webPreferences: {
      preload: path.join(sourceDirectory, 'preload.cjs'),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true,
      webSecurity: true,
      allowRunningInsecureContent: false,
    },
  });

  mainWindow.webContents.setWindowOpenHandler(() => ({ action: 'deny' }));
  mainWindow.webContents.on('will-navigate', (event, targetUrl) => {
    try {
      if (new URL(targetUrl).origin !== rendererOrigin) event.preventDefault();
    } catch {
      event.preventDefault();
    }
  });
  mainWindow.webContents.on('will-redirect', (event, targetUrl) => {
    try {
      if (new URL(targetUrl).origin !== rendererOrigin) event.preventDefault();
    } catch {
      event.preventDefault();
    }
  });

  await mainWindow.loadURL(rendererUrl);
  mainWindow.show();
}

async function waitForRendererPing() {
  if (!mainWindow) throw new Error('No se creó la ventana de la aplicación.');
  const deadline = Date.now() + 15000;
  while (Date.now() < deadline) {
    const status = await mainWindow.webContents.executeJavaScript(
      "document.querySelector('#backend-status')?.dataset.status ?? 'loading'",
      true,
    );
    if (status === 'ok') {
      const navigationWorks = await mainWindow.webContents.executeJavaScript(`(async () => {
        const home = document.querySelector('[data-nav-id="home"]');
        const catalog = document.querySelector('[data-nav-id="catalog"]');
        const categories = document.querySelector('[data-nav-id="categories"]');
        const inventory = document.querySelector('[data-nav-id="inventory"]');
        const customers = document.querySelector('[data-nav-id="customers"]');
        const orders = document.querySelector('[data-nav-id="orders"]');
        const reports = document.querySelector('[data-nav-id="reports"]');
        const settings = document.querySelector('[data-nav-id="settings"]');
        const placeholders = [...document.querySelectorAll('[data-nav-id]')]
          .filter((item) => !['home', 'catalog', 'categories', 'inventory', 'customers', 'orders', 'reports', 'settings'].includes(item.dataset.navId));
        if (!home || !catalog || !categories || !inventory || !customers || !orders || !reports
            || !settings
            || inventory.tagName !== 'A' || customers.tagName !== 'A' || orders.tagName !== 'A'
            || reports.tagName !== 'A' || settings.tagName !== 'A'
            || placeholders.length !== 0) return false;
        home.click();
        await new Promise((resolve) => setTimeout(resolve, 50));
        if (document.querySelector('.topbar h1')?.textContent !== 'Resumen de la tienda'
            || !document.querySelector('[name="report-period"]')) return false;
        reports.click();
        await new Promise((resolve) => setTimeout(resolve, 50));
        if (reports.getAttribute('aria-current') !== 'page' || location.hash !== '#/reports'
            || document.querySelector('.topbar h1')?.textContent !== 'Reportes'
            || !document.querySelector('[name="report-kind"]')) return false;
        const exportDeadline = Date.now() + 15000;
        let exportButton;
        while (Date.now() < exportDeadline) {
          exportButton = [...document.querySelectorAll('button')]
            .find((button) => button.textContent.includes('Exportar CSV'));
          if (exportButton && !exportButton.disabled) break;
          await new Promise((resolve) => setTimeout(resolve, 100));
        }
        if (!exportButton || exportButton.disabled) return false;
        exportButton.click();
        while (Date.now() < exportDeadline) {
          if (document.body.innerText.includes('El reporte CSV se guardó correctamente.')) break;
          await new Promise((resolve) => setTimeout(resolve, 100));
        }
        if (!document.body.innerText.includes('El reporte CSV se guardó correctamente.')) return false;
        const storeProfileResponse = await window.ranik.api.request({
          path: '/api/store-profile',
          method: 'GET',
        });
        const storeProfile = storeProfileResponse.status === 200
          ? JSON.parse(storeProfileResponse.body)
          : undefined;
        if (storeProfile?.currencyCode !== 'COP'
            || storeProfile?.timezone !== 'America/Bogota'
            || typeof storeProfile?.commercialName !== 'string') return false;
        settings.click();
        await new Promise((resolve) => setTimeout(resolve, 100));
        if (settings.getAttribute('aria-current') !== 'page'
            || location.hash !== '#/settings/store'
            || document.querySelector('.topbar h1')?.textContent !== 'Perfil del negocio'
            || !document.querySelector('[name="commercialName"]')) return false;
        const unauthorizedLogoRoute = await window.ranik.api.request({
          path: '/api/store-profile/logo',
          method: 'GET',
        }).then(() => false, () => true);
        if (!unauthorizedLogoRoute) return false;
        inventory.click();
        await new Promise((resolve) => setTimeout(resolve, 50));
        const pageTitle = document.querySelector('.topbar h1');
        const inventorySearch = document.querySelector('[name="inventory-search"]');
        if (inventory.getAttribute('aria-current') !== 'page' || location.hash !== '#/inventory'
            || pageTitle?.textContent !== 'Inventario' || !inventorySearch) return false;
        customers.click();
        await new Promise((resolve) => setTimeout(resolve, 50));
        const customerSearch = document.querySelector('[name="customer-search"]');
        if (customers.getAttribute('aria-current') !== 'page' || location.hash !== '#/customers'
            || document.querySelector('.topbar h1')?.textContent !== 'Clientes' || !customerSearch) return false;
        orders.click();
        await new Promise((resolve) => setTimeout(resolve, 50));
        const orderSearch = document.querySelector('[name="order-search"]');
        if (orders.getAttribute('aria-current') !== 'page' || location.hash !== '#/orders'
            || document.querySelector('.topbar h1')?.textContent !== 'Pedidos' || !orderSearch) return false;
        [...document.querySelectorAll('button')].find((button) => button.textContent.includes('Nuevo pedido'))?.click();
        await new Promise((resolve) => setTimeout(resolve, 50));
        if (!document.querySelector('[name="order-variant-search"]')
            || !document.querySelector('[role="dialog"]')) return false;
        document.querySelector('.dialog-close')?.click();
        home.click();
        await new Promise((resolve) => setTimeout(resolve, 50));
        return home.getAttribute('aria-current') === 'page' && location.hash === '#/';
      })()`, true);
      if (!navigationWorks) throw new Error('La navegación inicial no se comportó como se esperaba.');
      return;
    }
    if (status === 'error') throw new Error('React no pudo completar la llamada al endpoint de prueba.');
    await new Promise((resolve) => setTimeout(resolve, 100));
  }
  throw new Error('La interfaz React no confirmó la respuesta del backend a tiempo.');
}

async function closeBackend() {
  const child = backendProcess;
  backendProcess = undefined;
  if (!child || child.exitCode !== null || child.signalCode !== null) return true;

  try {
    child.stdin.write('SHUTDOWN\n', 'utf8');
    child.stdin.end();
  } catch {
    // Si el canal ya cerró, se espera la terminación y luego se usa el límite de seguridad.
  }

  const exitedGracefully = await waitForExit(child, 12000);
  if (exitedGracefully) return true;

  child.kill();
  return waitForExit(child, 3000);
}

async function requestApplicationQuit() {
  if (shutdownPromise) return shutdownPromise;
  stopping = true;
  shutdownPromise = (async () => {
    const backendStopped = await closeBackend();
    if (viteServer) {
      await viteServer.close();
      viteServer = undefined;
    }
    if (mainWindow && !mainWindow.isDestroyed()) mainWindow.destroy();
    allowQuit = true;
    app.exit(backendStopped ? 0 : 2);
  })();
  return shutdownPromise;
}

async function runSmokeChecks() {
  printSmokeResult('SMOKE_BACKEND_PID', backendProcess.pid);
  await waitForRendererPing();
  printSmokeResult('SMOKE_RENDERER', 'ok');
  const apiProbe = await mainWindow.webContents.executeJavaScript(
    "window.ranik.api.request({ path: '/api/catalog/categories', method: 'GET' })",
    true,
  );
  if (apiProbe.status !== 200 || !Array.isArray(JSON.parse(apiProbe.body))) {
    throw new Error('La llamada REST desde el preload no devolvió la colección esperada.');
  }
  const inventoryProbe = await mainWindow.webContents.executeJavaScript(
    "window.ranik.api.request({ path: '/api/inventory?page=0&size=1', method: 'GET' })",
    true,
  );
  const inventoryPage = inventoryProbe.status === 200 ? JSON.parse(inventoryProbe.body) : undefined;
  if (!Array.isArray(inventoryPage?.content) || typeof inventoryPage.totalElements !== 'number') {
    throw new Error('La llamada REST de inventario no devolvió la página esperada.');
  }
  const customerListProbe = await mainWindow.webContents.executeJavaScript(
    "window.ranik.api.request({ path: '/api/customers?page=0&size=1', method: 'GET' })",
    true,
  );
  const customerPage = customerListProbe.status === 200 ? JSON.parse(customerListProbe.body) : undefined;
  if (!Array.isArray(customerPage?.content) || typeof customerPage.totalElements !== 'number') {
    throw new Error('La llamada REST de clientes no devolvió la página esperada.');
  }
  const orderProbes = await mainWindow.webContents.executeJavaScript(`(async () => {
    const request = window.ranik.api.request;
    const list = await request({ path: '/api/orders?page=0&size=1', method: 'GET' });
    const variants = await request({ path: '/api/orders/variants?page=0&size=1', method: 'GET' });
    const invalidCreate = await request({ path: '/api/orders', method: 'POST', body: {} });
    const missingOrder = await request({
      path: '/api/orders/00000000-0000-0000-0000-000000000000',
      method: 'GET',
    });
    const missingOrderAction = await request({
      path: '/api/orders/00000000-0000-0000-0000-000000000000/confirm',
      method: 'POST',
    });
    const missingShipment = await request({
      path: '/api/shipments/00000000-0000-0000-0000-000000000000',
      method: 'GET',
    });
    const missingShipmentAction = await request({
      path: '/api/shipments/00000000-0000-0000-0000-000000000000/resume',
      method: 'POST',
    });
    const missingOrderPayments = await request({
      path: '/api/orders/00000000-0000-0000-0000-000000000000/payments',
      method: 'GET',
    });
    const missingPayment = await request({
      path: '/api/payments/00000000-0000-0000-0000-000000000000',
      method: 'GET',
    });
    const missingPaymentVoid = await request({
      path: '/api/payments/00000000-0000-0000-0000-000000000000/void',
      method: 'POST',
      body: { reason: 'Prueba de allowlist' },
    });
    const listPage = list.status === 200 ? JSON.parse(list.body) : undefined;
    const variantPage = variants.status === 200 ? JSON.parse(variants.body) : undefined;
    return Array.isArray(listPage?.content) && Array.isArray(variantPage?.content)
      && invalidCreate.status === 400
      && missingOrder.status === 404 && missingOrderAction.status === 404
      && missingShipment.status === 404 && missingShipmentAction.status === 404
      && missingOrderPayments.status === 404 && missingPayment.status === 404
      && missingPaymentVoid.status === 404;
  })()`, true);
  if (!orderProbes) throw new Error('Las rutas permitidas de pedidos y envíos no respondieron como se esperaba.');
  const reportProbes = await mainWindow.webContents.executeJavaScript(`(async () => {
    const request = window.ranik.api.request;
    const dateRange = 'from=2026-01-01&to=2026-01-02';
    const dashboard = await request({ path: '/api/dashboard?' + dateRange, method: 'GET' });
    const sales = await request({ path: '/api/reports/sales?' + dateRange + '&page=0&size=1', method: 'GET' });
    const receipts = await request({ path: '/api/reports/receipts?' + dateRange + '&page=0&size=1', method: 'GET' });
    const receivables = await request({ path: '/api/reports/receivables?' + dateRange + '&page=0&size=1', method: 'GET' });
    const inventory = await request({ path: '/api/reports/inventory?page=0&size=1', method: 'GET' });
    if ([dashboard, sales, receipts, receivables, inventory].some((response) => response.status !== 200)) {
      return false;
    }
    const dashboardData = JSON.parse(dashboard.body);
    const salesData = JSON.parse(sales.body);
    const receiptsData = JSON.parse(receipts.body);
    const receivablesData = JSON.parse(receivables.body);
    const inventoryData = JSON.parse(inventory.body);
    return typeof dashboardData.salesTotalCop === 'string'
      && Array.isArray(salesData.orders.content)
      && Array.isArray(receiptsData.payments.content)
      && Array.isArray(receivablesData.orders.content)
      && Array.isArray(inventoryData.variants.content);
  })()`, true);
  if (!reportProbes) throw new Error('Los endpoints permitidos de dashboard y reportes no respondieron como se esperaba.');
  const paymentUiProbe = await mainWindow.webContents.executeJavaScript(`(async () => {
    const request = window.ranik.api.request;
    const suffix = Date.now();
    const categoryResponse = await request({
      path: '/api/catalog/categories',
      method: 'POST',
      body: { name: 'Smoke pagos ' + suffix, description: null },
    });
    if (categoryResponse.status !== 201) return 'No se pudo crear la categoría de prueba.';
    const category = JSON.parse(categoryResponse.body);
    const productResponse = await request({
      path: '/api/catalog/products',
      method: 'POST',
      body: {
        categoryId: category.id,
        name: 'Producto smoke pagos ' + suffix,
        description: null,
        origin: null,
        region: null,
        variety: null,
        process: null,
        flavorNotes: null,
        roastProfile: null,
      },
    });
    if (productResponse.status !== 201) return 'No se pudo crear el producto de prueba.';
    const product = JSON.parse(productResponse.body);
    const variantResponse = await request({
      path: '/api/catalog/products/' + product.id + '/variants',
      method: 'POST',
      body: {
        sku: 'SMOKE-' + suffix,
        presentationGrams: 250,
        grindMode: 'GROUND',
        priceCop: 25000,
        minimumStock: 0,
      },
    });
    if (variantResponse.status !== 201) return 'No se pudo crear la variante de prueba.';
    const variant = JSON.parse(variantResponse.body);
    const orderResponse = await request({
      path: '/api/orders',
      method: 'POST',
      body: {
        customerId: null,
        buyerName: 'Comprador smoke',
        buyerPhone: null,
        channel: 'PRESENCIAL',
        deliveryMode: 'HOME',
        shippingCop: 5000,
        recipientName: 'Receptor smoke',
        recipientPhone: null,
        deliveryAddress: 'Dirección de prueba',
        notes: null,
        items: [{ variantId: variant.id, quantity: 1 }],
      },
    });
    if (orderResponse.status !== 201) return 'No se pudo crear el pedido de prueba.';
    const order = JSON.parse(orderResponse.body);
    location.hash = '#/orders/' + order.id;
    const waitFor = async (test) => {
      for (let attempt = 0; attempt < 50; attempt += 1) {
        if (test()) return true;
        await new Promise((resolve) => setTimeout(resolve, 100));
      }
      return false;
    };
    if (!await waitFor(() => document.querySelector('#order-payments-title'))) {
      return 'El detalle del pedido no mostró el historial de pagos.';
    }
    const registerButton = [...document.querySelectorAll('button')]
      .find((button) => button.textContent.trim() === 'Registrar pago');
    if (!registerButton) return 'No se mostró la acción para registrar pagos.';
    registerButton.click();
    if (!await waitFor(() => document.querySelector('[name="payment-amount"]'))) {
      return 'No se abrió el formulario de pagos.';
    }
    const amountInput = document.querySelector('[name="payment-amount"]');
    Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').set.call(amountInput, '1000');
    amountInput.dispatchEvent(new Event('input', { bubbles: true }));
    amountInput.dispatchEvent(new Event('change', { bubbles: true }));
    const reviewPayment = [...document.querySelectorAll('[role="dialog"] button')]
      .find((button) => button.textContent.trim() === 'Revisar pago');
    if (!reviewPayment) return 'No se encontró la revisión previa del pago.';
    reviewPayment.click();
    const confirmPayment = await waitFor(() => [...document.querySelectorAll('[role="dialog"] button')]
      .some((button) => button.textContent.trim() === 'Confirmar y registrar pago'));
    if (!confirmPayment) return 'No se solicitó confirmación antes de registrar el pago.';
    [...document.querySelectorAll('[role="dialog"] button')]
      .find((button) => button.textContent.trim() === 'Confirmar y registrar pago').click();
    if (!await waitFor(() => document.querySelector('.order-payment-summary-heading')
      ?.textContent.includes('Pago parcial'))) {
      return 'El resumen del pedido no se actualizó después del pago.';
    }
    const listResponse = await request({
      path: '/api/orders/' + order.id + '/payments?page=0&size=20',
      method: 'GET',
    });
    const paymentPage = listResponse.status === 200 ? JSON.parse(listResponse.body) : undefined;
    if (paymentPage?.content?.length !== 1) return 'El historial paginado de pagos no devolvió el registro.';
    const paymentId = paymentPage.content[0].id;
    const detailResponse = await request({ path: '/api/payments/' + paymentId, method: 'GET' });
    if (detailResponse.status !== 200 || JSON.parse(detailResponse.body).status !== 'RECEIVED') {
      return 'No se pudo consultar el detalle del pago.';
    }
    const voidButton = [...document.querySelectorAll('button')]
      .find((button) => button.textContent.trim() === 'Anular registro erróneo');
    if (!voidButton) return 'No se mostró la acción para corregir un registro erróneo.';
    voidButton.click();
    if (!await waitFor(() => document.querySelector('#payment-void-reason'))) {
      return 'No se abrió el formulario de anulación.';
    }
    const reasonInput = document.querySelector('#payment-void-reason');
    Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype, 'value')
      .set.call(reasonInput, 'Registro de prueba sin dinero recibido');
    reasonInput.dispatchEvent(new Event('input', { bubbles: true }));
    reasonInput.dispatchEvent(new Event('change', { bubbles: true }));
    const reviewVoid = [...document.querySelectorAll('[role="dialog"] button')]
      .find((button) => button.textContent.trim() === 'Revisar anulación');
    if (!reviewVoid) return 'No se encontró la revisión previa de la anulación.';
    reviewVoid.click();
    const confirmVoid = await waitFor(() => [...document.querySelectorAll('[role="dialog"] button')]
      .some((button) => button.textContent.trim() === 'Confirmar anulación'));
    if (!confirmVoid) return 'No se solicitó confirmación antes de anular.';
    [...document.querySelectorAll('[role="dialog"] button')]
      .find((button) => button.textContent.trim() === 'Confirmar anulación').click();
    if (!await waitFor(() => document.querySelector('.order-payment-summary-heading')
      ?.textContent.includes('Sin pago'))) {
      return 'El saldo del pedido no se recalculó tras la anulación.';
    }
    const voidedResponse = await request({ path: '/api/payments/' + paymentId, method: 'GET' });
    if (voidedResponse.status !== 200 || JSON.parse(voidedResponse.body).status !== 'VOIDED') {
      return 'El registro anulado no conservó su estado en la consulta.';
    }
    return true;
  })()`, true);
  if (paymentUiProbe !== true) {
    throw new Error(`El smoke test del flujo de pagos falló: ${paymentUiProbe}`);
  }
  const customerProbe = await mainWindow.webContents.executeJavaScript(`(async () => {
    const request = window.ranik.api.request;
    const created = await request({
      path: '/api/customers',
      method: 'POST',
      body: {
        name: 'Cliente smoke ' + Date.now(),
        phone: '+57 300 000 0001',
        email: null,
        notes: 'Prueba de integración Electron',
      },
    });
    if (created.status !== 201) return false;
    const customer = JSON.parse(created.body);
    if (!customer.id || 'phoneNormalized' in customer) return false;
    const path = '/api/customers/' + customer.id;
    const loaded = await request({ path, method: 'GET' });
    if (loaded.status !== 200 || JSON.parse(loaded.body).id !== customer.id) return false;
    const updated = await request({
      path,
      method: 'PUT',
      body: { name: customer.name, phone: customer.phoneDisplay, email: customer.email, notes: customer.notes },
    });
    if (updated.status !== 200) return false;
    const deactivated = await request({
      path: path + '/status',
      method: 'PATCH',
      body: { active: false },
    });
    if (deactivated.status !== 200 || JSON.parse(deactivated.body).active !== false) return false;
    const activated = await request({
      path: path + '/status',
      method: 'PATCH',
      body: { active: true },
    });
    return activated.status === 200 && JSON.parse(activated.body).active === true;
  })()`, true);
  if (!customerProbe) throw new Error('Las operaciones REST principales de clientes fallaron desde el preload.');
  const movementProbe = await mainWindow.webContents.executeJavaScript(
    "window.ranik.api.request({ path: '/api/inventory/variants/00000000-0000-0000-0000-000000000000/movements', " +
      "method: 'POST', body: { type: 'RECEIPT', quantity: 1, reason: 'Prueba de allowlist' } })",
    true,
  );
  if (movementProbe.status !== 404) {
    throw new Error('El método POST no alcanzó el endpoint de movimientos permitido.');
  }
  const restrictedRoutesBlocked = await mainWindow.webContents.executeJavaScript(`(async () => {
    const requests = [
      { path: '/api/customers/not-a-uuid', method: 'GET' },
      { path: '/api/customers/00000000-0000-0000-0000-000000000000', method: 'DELETE' },
      { path: '/api/customers/00000000-0000-0000-0000-000000000000/status', method: 'GET' },
      { path: '/api/inventory/other', method: 'GET' },
      { path: '/api/inventory', method: 'POST' },
      { path: '/api/inventory/variants/00000000-0000-0000-0000-000000000000/movements', method: 'PUT' },
      { path: '/api/orders/not-a-uuid', method: 'GET' },
      { path: '/api/orders/00000000-0000-0000-0000-000000000000', method: 'DELETE' },
      { path: '/api/orders/00000000-0000-0000-0000-000000000000/unknown', method: 'POST' },
      { path: '/api/orders/00000000-0000-0000-0000-000000000000/confirm', method: 'GET' },
      { path: '/api/shipments/00000000-0000-0000-0000-000000000000', method: 'PUT' },
      { path: '/api/shipments/00000000-0000-0000-0000-000000000000/unknown', method: 'POST' },
      { path: '/api/orders/00000000-0000-0000-0000-000000000000/payments', method: 'PUT' },
      { path: '/api/payments/00000000-0000-0000-0000-000000000000', method: 'DELETE' },
      { path: '/api/payments/00000000-0000-0000-0000-000000000000/void', method: 'GET' },
      { path: '/api/dashboard', method: 'POST' },
      { path: '/api/reports/sales?from=2026-01-01&to=2026-01-02', method: 'POST' },
      { path: '/api/reports/other', method: 'GET' },
    ];
    for (const request of requests) {
      try {
        await window.ranik.api.request(request);
        return false;
      } catch {
        // The Main process must reject every route/method outside the inventory allowlist.
      }
    }
    return true;
  })()`, true);
  if (!restrictedRoutesBlocked) throw new Error('El puente aceptó una ruta o método ajeno a la allowlist.');
  const invalidCsvRequestRejected = await mainWindow.webContents.executeJavaScript(`(async () => {
    try {
      await window.ranik.exportReportCsv('../outside.csv', 'contenido');
      return false;
    } catch {
      return true;
    }
  })()`, true);
  if (!invalidCsvRequestRejected) throw new Error('El puente CSV aceptó un nombre de archivo no permitido.');
  printSmokeResult('SMOKE_CUSTOMERS_API', 'ok');
  printSmokeResult('SMOKE_INVENTORY_API', 'ok');
  printSmokeResult('SMOKE_ORDERS_API', 'ok');
  printSmokeResult('SMOKE_PAYMENTS_API', 'ok');
  printSmokeResult('SMOKE_REPORTS_API', 'ok');
  printSmokeResult('SMOKE_API_ALLOWLIST', 'ok');
  const isolatedBridge = await mainWindow.webContents.executeJavaScript(
    "typeof require === 'undefined' && typeof process === 'undefined' && " +
      "Object.keys(window.ranik).sort().join(',') === 'api,exportReportCsv,ping'",
    true,
  );
  if (!isolatedBridge) throw new Error('El renderer expone capacidades que deberían permanecer en Electron Main.');
  printSmokeResult('SMOKE_API_BRIDGE', 'ok');
  if (!isSmokeHold) app.quit();
}

app.on('before-quit', (event) => {
  if (allowQuit) return;
  event.preventDefault();
  void requestApplicationQuit();
});

app.on('window-all-closed', () => {
  if (process.platform !== 'darwin') app.quit();
});

app.whenReady().then(async () => {
  try {
    registerIpcHandlers();
    await startBackend();
    const rendererUrl = isProductionMode
      ? `http://127.0.0.1:${backendPort}/`
      : await createDevelopmentServer();
    await createMainWindow(rendererUrl);
    if (isSmokeTest) await runSmokeChecks();
  } catch (error) {
    const message = error instanceof Error ? error.message : 'Error de inicio desconocido.';
    if (expectsJavaFailure) {
      printSmokeResult('SMOKE_BACKEND_UNAVAILABLE', 'handled');
      await requestApplicationQuit();
      return;
    }
    process.stderr.write(`No se pudo iniciar Ranik Store: ${message}\n`);
    if (app.isReady() && !isSmokeTest) {
      dialog.showErrorBox('No se pudo iniciar Ranik Store', message);
    }
    await requestApplicationQuit();
  }
});

app.on('activate', () => {
  if (BrowserWindow.getAllWindows().length === 0 && startupComplete) app.quit();
});
