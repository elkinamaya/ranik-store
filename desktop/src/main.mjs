import { app, BrowserWindow, dialog, ipcMain } from 'electron';
import { randomBytes } from 'node:crypto';
import { spawn } from 'node:child_process';
import { existsSync, mkdirSync } from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const sourceDirectory = path.dirname(fileURLToPath(import.meta.url));
const projectRoot = path.resolve(sourceDirectory, '../..');
const isSmokeTest = process.argv.includes('--smoke-test');
const isSmokeHold = process.argv.includes('--smoke-test-hold');
const expectsJavaFailure = process.argv.includes('--smoke-test-java-unavailable');
const isProductionMode = app.isPackaged || process.argv.includes('--production');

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

function databaseUrl() {
  const dataDirectory = isSmokeTest
    ? path.join(app.getPath('temp'), 'ranik-store-desktop-smoke')
    : app.getPath('userData');
  mkdirSync(dataDirectory, { recursive: true });
  const databasePath = path.join(dataDirectory, 'ranik-store.db').replaceAll('\\', '/');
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
  ipcMain.handle('ranik:ping', async (event) => {
    const frame = event.senderFrame;
    if (!frame || frame.parent !== null || new URL(frame.url).origin !== rendererOrigin) {
      throw new Error('Origen de renderer no autorizado.');
    }

    try {
      const response = await backendRequest('/api/desktop/ping');
      if (!response.ok) return { ok: false, message: 'Spring Boot rechazó la solicitud de prueba.' };
      const result = await response.json();
      return { ok: result.status === 'ok', message: result.message };
    } catch {
      return { ok: false, message: 'No se pudo contactar el servicio local.' };
    }
  });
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
    if (status === 'ok') return;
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
