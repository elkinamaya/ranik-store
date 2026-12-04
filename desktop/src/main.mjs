import { app, BrowserWindow, dialog, ipcMain, shell } from 'electron';
import { createHash, randomBytes, randomUUID } from 'node:crypto';
import { spawn } from 'node:child_process';
import { createReadStream, createWriteStream, existsSync, mkdirSync } from 'node:fs';
import { appendFile, mkdir, readFile, rename, rm, stat, unlink, writeFile } from 'node:fs/promises';
import { Readable } from 'node:stream';
import { pipeline } from 'node:stream/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import {
  classifyAutomaticBackupTaskError,
  registerAutomaticBackupTask as registerWindowsAutomaticBackupTask,
} from './automatic-backup-task.mjs';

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
const documentIdPattern = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;
const documentRoutes = Object.freeze({
  order: { path: (id) => `/api/documents/orders/${id}.pdf`, prefix: 'pedido' },
  payment: { path: (id) => `/api/documents/payments/${id}.pdf`, prefix: 'pago' },
  delivery: { path: (id) => `/api/documents/shipments/${id}.pdf`, prefix: 'entrega' },
});
const maxPdfBytes = 20 * 1024 * 1024;
const maxBackupBytes = 2 * 1024 * 1024 * 1024;

let backendProcess;
let backendPort;
let sessionToken;
let viteServer;
let mainWindow;
let rendererOrigin;
let startupComplete = false;
let stopping = false;
let restartingBackend = false;
let allowQuit = false;
let shutdownPromise;
let backendStderr = '';
let smokeBackupPath;
let automaticBackupTaskStatus = {
  state: 'PENDING',
  message: 'La programación de la copia automática está pendiente.',
};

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

function backupsDirectory() {
  return path.join(applicationDataDirectory(), 'backups');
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
  startupComplete = false;
  const jar = backendJar();
  if (!existsSync(jar)) {
    throw new Error('No se encontró el JAR del backend. Ejecuta primero el comando de inicio documentado.');
  }

  sessionToken = randomBytes(32).toString('base64url');
  const child = spawn(javaExecutable(), [
    '-jar', jar,
    `--server.port=${backendPort ?? 0}`,
    `--spring.datasource.url=${databaseUrl()}`,
    '--spring.datasource.driver-class-name=org.sqlite.JDBC',
    `--ranik.store-profile.media-directory=${path.join(applicationDataDirectory(), 'store-media')}`,
    `--ranik.backup.directory=${backupsDirectory()}`,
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
      if (startupComplete && !stopping && !restartingBackend) {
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

async function backupApiRequest(pathname, method, body, timeoutMs = 30000) {
  const response = await fetch(`http://127.0.0.1:${backendPort}${pathname}`, {
    method,
    headers: {
      'X-Ranik-Session': sessionToken,
      ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
    },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }),
    signal: AbortSignal.timeout(timeoutMs),
  });
  const text = await response.text();
  if (!response.ok) {
    let message = `El servicio local rechazó la operación de copia (HTTP ${response.status}).`;
    try {
      const payload = JSON.parse(text);
      if (typeof payload.message === 'string') message = payload.message;
    } catch {
      // Do not surface unstructured backend response content.
    }
    throw new Error(message);
  }
  if (!text) return undefined;
  try {
    return JSON.parse(text);
  } catch {
    throw new Error('El servicio local devolvió una respuesta de copia no válida.');
  }
}

async function uploadBackupFile(importId, selectedPath) {
  const size = (await stat(selectedPath)).size;
  if (size < 1 || size > maxBackupBytes) {
    throw new Error('La copia debe tener un tamaño mayor que cero y no superar 2 GB.');
  }
  const response = await fetch(
    `http://127.0.0.1:${backendPort}/api/backups/imports/${importId}.rse`,
    {
      method: 'PUT',
      headers: {
        'X-Ranik-Session': sessionToken,
        'Content-Type': 'application/octet-stream',
        'Content-Length': String(size),
      },
      body: Readable.toWeb(createReadStream(selectedPath)),
      duplex: 'half',
      signal: AbortSignal.timeout(10 * 60 * 1000),
    },
  );
  if (!response.ok) {
    throw new Error(`No fue posible preparar el archivo seleccionado (HTTP ${response.status}).`);
  }
}

async function downloadBackupFile(operationId, checksum, destination) {
  const response = await fetch(
    `http://127.0.0.1:${backendPort}/api/backups/exports/${operationId}.rse`,
    {
      headers: { 'X-Ranik-Session': sessionToken },
      signal: AbortSignal.timeout(10 * 60 * 1000),
    },
  );
  if (!response.ok || !response.body) {
    throw new Error(`No fue posible descargar la copia cifrada (HTTP ${response.status}).`);
  }
  const expectedSize = Number(response.headers.get('content-length'));
  if (!Number.isSafeInteger(expectedSize) || expectedSize < 1 || expectedSize > maxBackupBytes) {
    throw new Error('El tamaño informado por el servicio para la copia no es válido.');
  }

  const temporary = `${destination}.${randomUUID()}.partial`;
  const digest = createHash('sha256');
  let written = 0;
  const input = Readable.fromWeb(response.body);
  input.on('data', (chunk) => {
    written += chunk.length;
    digest.update(chunk);
    if (written > maxBackupBytes) input.destroy(new Error('La copia cifrada supera el límite permitido.'));
  });
  try {
    await pipeline(input, createWriteStream(temporary, { flags: 'wx' }));
    if (written !== expectedSize || digest.digest('hex') !== checksum) {
      throw new Error('La copia descargada está incompleta o no coincide con su verificación.');
    }
    await rename(temporary, destination);
  } catch (error) {
    await unlink(temporary).catch(() => {});
    throw error;
  }
}

async function removeIfExists(target) {
  await rm(target, { recursive: true, force: true });
}

function restoreUserMessage(error, stage) {
  const text = error instanceof Error ? error.message : String(error);
  const normalized = text.toLocaleLowerCase('es');
  if (/contraseña.*incorrecta|contraseña es incorrecta|incorrecta o el archivo fue alterado/.test(normalized)) {
    return 'No se pudo abrir la copia de seguridad. Verifica la contraseña e inténtalo nuevamente.';
  }
  if (/no se encontró el archivo|archivo seleccionado|no existe|enoent/.test(normalized)
      && /backup|copia|archivo|enoent/.test(normalized)) {
    return 'No se encontró el archivo de respaldo seleccionado. Verifica que siga disponible.';
  }
  if (/válida|dañad|alterad|completa|inválid|no es compatible/.test(normalized)) {
    return 'La copia de seguridad no es válida o está dañada. No se realizaron cambios en tus datos.';
  }
  if (stage === 'PREPARE') {
    return 'No fue posible preparar la restauración. Tus datos actuales no se han modificado.';
  }
  return 'No se pudo completar la restauración. La aplicación intentó conservar o recuperar los datos anteriores. Consulta el registro de diagnóstico si el problema continúa.';
}

async function logRestoreDiagnostic(operation, error, recoveryError) {
  const technical = error instanceof Error ? error.stack ?? error.message : String(error);
  const recovery = recoveryError instanceof Error
    ? `\nRecuperación: ${recoveryError.stack ?? recoveryError.message}`
    : '';
  try {
    await appendFile(
      path.join(applicationDataDirectory(), 'diagnostics.log'),
      `${new Date().toISOString()} [RESTORE:${operation}] ${technical}${recovery}\n`,
      'utf8',
    );
  } catch {
    // El diagnóstico no debe reemplazar el error comprensible de la restauración.
  }
}

function restoreTransactionDirectory(id) {
  if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/.test(id)) {
    throw new Error('El identificador de restauración no es válido.');
  }
  return path.join(backupsDirectory(), 'restore-transactions', id);
}

async function writeRestoreJournal(directory, journal) {
  await mkdir(directory, { recursive: true });
  const temporary = path.join(directory, 'journal.json.partial');
  await writeFile(temporary, JSON.stringify(journal), { flag: 'w' });
  await rename(temporary, path.join(directory, 'journal.json'));
}

async function moveIfPresent(source, destination) {
  if (existsSync(source)) {
    await mkdir(path.dirname(destination), { recursive: true });
    await rename(source, destination);
    return true;
  }
  return false;
}

async function rollbackRestore(id, journal) {
  const transaction = restoreTransactionDirectory(id);
  const dataDirectory = applicationDataDirectory();
  const database = path.join(dataDirectory, 'ranik-store.db');
  const media = path.join(dataDirectory, 'store-media');
  const oldDatabase = path.join(transaction, 'old-database.db');
  const oldMedia = path.join(transaction, 'old-media');
  for (const suffix of ['-wal', '-shm', '-journal']) {
    const oldSidecar = path.join(transaction, `old-database.db${suffix}`);
    const liveSidecar = `${database}${suffix}`;
    if (journal.sidecars[suffix]) {
      if (existsSync(oldSidecar)) {
        await unlink(liveSidecar).catch((error) => {
          if (error.code !== 'ENOENT') throw error;
        });
        await rename(oldSidecar, liveSidecar);
      }
    } else {
      await unlink(liveSidecar).catch((error) => {
        if (error.code !== 'ENOENT') throw error;
      });
    }
  }
  if (existsSync(oldDatabase)) {
    await unlink(database).catch((error) => {
      if (error.code !== 'ENOENT') throw error;
    });
    await rename(oldDatabase, database);
  } else if (!journal.hadDatabase) {
    await unlink(database).catch((error) => {
      if (error.code !== 'ENOENT') throw error;
    });
  }
  if (existsSync(oldMedia)) {
    await removeIfExists(media);
    await rename(oldMedia, media);
  } else if (!journal.hadMedia) {
    await removeIfExists(media);
  }
}

async function swapRestoredFiles(id) {
  const transaction = restoreTransactionDirectory(id);
  const stage = path.join(backupsDirectory(), 'restore-staging', id, 'content');
  const dataDirectory = applicationDataDirectory();
  const database = path.join(dataDirectory, 'ranik-store.db');
  const media = path.join(dataDirectory, 'store-media');
  const stagedDatabase = path.join(stage, 'database', 'ranik-store.db');
  const stagedMedia = path.join(stage, 'media');
  if (!existsSync(stagedDatabase) || !existsSync(stagedMedia)) {
    throw new Error('La copia preparada no contiene la base de datos o los archivos necesarios.');
  }
  await mkdir(transaction, { recursive: true });
  const journal = {
    id,
    status: 'PREPARING',
    hadDatabase: existsSync(database),
    hadMedia: existsSync(media),
    sidecars: {},
  };
  for (const suffix of ['-wal', '-shm', '-journal']) {
    journal.sidecars[suffix] = existsSync(`${database}${suffix}`);
  }
  await writeRestoreJournal(transaction, journal);
  try {
    await rename(stagedDatabase, path.join(transaction, 'new-database.db'));
    await rename(stagedMedia, path.join(transaction, 'new-media'));
    await moveIfPresent(database, path.join(transaction, 'old-database.db'));
    await moveIfPresent(media, path.join(transaction, 'old-media'));
    for (const suffix of ['-wal', '-shm', '-journal']) {
      await moveIfPresent(`${database}${suffix}`, path.join(transaction, `old-database.db${suffix}`));
    }
    await rename(path.join(transaction, 'new-database.db'), database);
    await rename(path.join(transaction, 'new-media'), media);
    journal.status = 'SWAPPED';
    await writeRestoreJournal(transaction, journal);
    return journal;
  } catch (error) {
    await rollbackRestore(id, journal);
    await removeIfExists(transaction);
    throw error;
  }
}

async function recoverInterruptedRestores() {
  const root = path.join(backupsDirectory(), 'restore-transactions');
  if (!existsSync(root)) return;
  const { readdir } = await import('node:fs/promises');
  for (const id of await readdir(root)) {
    const transaction = restoreTransactionDirectory(id);
    const journalPath = path.join(transaction, 'journal.json');
    let journal;
    try {
      journal = JSON.parse(await readFile(journalPath, 'utf8'));
    } catch (error) {
      if (error.code === 'ENOENT') {
        await removeIfExists(transaction);
        continue;
      }
      throw new Error(`No se puede verificar la recuperación pendiente ${id}: ${error.message}`);
    }
    if (journal.id !== id || !['PREPARING', 'SWAPPED', 'COMMITTED'].includes(journal.status)) {
      throw new Error(`El registro de recuperación ${id} no es válido.`);
    }
    if (journal.status !== 'COMMITTED') await rollbackRestore(id, journal);
    await removeIfExists(transaction);
  }
}

async function registerAutomaticBackupTask() {
  if (process.platform !== 'win32') {
    return {
      state: 'PENDING',
      message: 'La programación diaria solo está disponible en Windows.',
    };
  }
  if (isSmokeTest) {
    return {
      state: 'PENDING',
      message: 'La programación se omitió durante las pruebas automatizadas.',
    };
  }
  const taskUser = process.env.USERDOMAIN && process.env.USERNAME
    ? `${process.env.USERDOMAIN}\\${process.env.USERNAME}`
    : process.env.USERNAME;
  if (!taskUser) throw new Error('No se pudo determinar la cuenta de Windows para programar las copias.');

  const java = javaExecutable();
  const jar = backendJar();
  const dataDirectory = applicationDataDirectory();
  const database = databaseUrl();
  const backupDirectory = backupsDirectory();
  const diagnosticLog = path.join(dataDirectory, 'automatic-backup.log');
  const workingDirectory = app.isPackaged ? path.dirname(jar) : projectRoot;
  await registerWindowsAutomaticBackupTask({
    taskUser,
    java,
    jar,
    databaseUrl: database,
    mediaDirectory: path.join(dataDirectory, 'store-media'),
    backupDirectory,
    diagnosticLog,
    workingDirectory,
    applicationDataDirectory: dataDirectory,
  });
  return {
    state: 'SCHEDULED',
    message: 'La copia automática diaria quedó programada para esta cuenta de Windows.',
  };
}

async function logAutomaticBackupTaskError(error, state) {
  const technicalDetails = error instanceof Error ? error.stack ?? error.message : String(error);
  const commandOutput = typeof error?.output === 'string' && error.output
    ? `\nSalida del Programador de tareas:\n${error.output}\n`
    : '';
  const diagnostic = `${new Date().toISOString()} [${state}] No se pudo programar la copia automática.\n`
    + `${technicalDetails}${commandOutput}\n`;
  try {
    await appendFile(path.join(applicationDataDirectory(), 'diagnostics.log'), diagnostic, 'utf8');
  } catch (logError) {
    const message = logError instanceof Error ? logError.message : String(logError);
    process.stderr.write(`No se pudo guardar el diagnóstico de la tarea de copias: ${message}\n`);
  }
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

  ipcMain.handle('ranik:retry-startup', async () => {
    if (backendProcess) await closeBackend();
    if (viteServer) {
      await viteServer.close();
      viteServer = undefined;
    }
    app.relaunch();
    allowQuit = true;
    app.exit(0);
  });

  ipcMain.handle('ranik:open-startup-diagnostics', async () => {
    const diagnostics = path.join(applicationDataDirectory(), 'diagnostics.log');
    await mkdir(applicationDataDirectory(), { recursive: true });
    await writeFile(diagnostics, await readFile(diagnostics, 'utf8').catch(() => 'Aún no hay diagnósticos registrados.\n'), 'utf8');
    await shell.openPath(diagnostics);
  });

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

  ipcMain.handle('ranik:automatic-backup-task-status', (event) => {
    assertTrustedFrame(event);
    return automaticBackupTaskStatus;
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

  ipcMain.handle('ranik:export-encrypted-backup', async (event, password) => {
    assertTrustedFrame(event);
    if (typeof password !== 'string' || password.length < 12 || password.length > 256) {
      throw new Error('La contraseña de la copia debe tener entre 12 y 256 caracteres.');
    }
    const prepared = await backupApiRequest('/api/backups/exports', 'POST', { password }, 10 * 60 * 1000);
    const fileName = `ranik-backup-${new Date().toISOString().replaceAll(':', '-').slice(0, 16)}.rse`;
    const selection = isSmokeTest
      ? { canceled: false, filePath: path.join(backupsDirectory(), 'smoke-export.rse') }
      : await dialog.showSaveDialog(mainWindow, {
        title: 'Exportar copia cifrada',
        defaultPath: path.join(app.getPath('documents'), fileName),
        filters: [{ name: 'Copia cifrada de Ranik Store', extensions: ['rse'] }],
      });
    if (selection.canceled || !selection.filePath) {
      await backupApiRequest(`/api/backups/exports/${prepared.operationId}/failed`, 'POST', {
        reason: 'La exportación fue cancelada antes de guardar el archivo.',
      });
      return { saved: false };
    }
    if (path.extname(selection.filePath).toLowerCase() !== '.rse') {
      await backupApiRequest(`/api/backups/exports/${prepared.operationId}/failed`, 'POST', {
        reason: 'La ruta seleccionada no tiene la extensión .rse.',
      });
      throw new Error('Guarda la copia usando la extensión .rse.');
    }

    try {
      await downloadBackupFile(prepared.operationId, prepared.checksum, selection.filePath);
      await backupApiRequest(`/api/backups/exports/${prepared.operationId}/complete`, 'POST', {
        path: selection.filePath,
        checksum: prepared.checksum,
        schemaVersion: prepared.schemaVersion,
        startedAt: prepared.startedAt,
      });
      if (isSmokeTest) smokeBackupPath = selection.filePath;
      return { saved: true };
    } catch (error) {
      await backupApiRequest(`/api/backups/exports/${prepared.operationId}/failed`, 'POST', {
        reason: error instanceof Error ? error.message : 'No fue posible guardar la exportación.',
      }).catch(() => {});
      throw error;
    }
  });

  ipcMain.handle('ranik:select-backup-for-restore', async (event) => {
    assertTrustedFrame(event);
    const selection = isSmokeTest && smokeBackupPath
      ? { canceled: false, filePaths: [smokeBackupPath] }
      : await dialog.showOpenDialog(mainWindow, {
        title: 'Seleccionar copia cifrada',
        properties: ['openFile'],
        filters: [{ name: 'Copia cifrada de Ranik Store', extensions: ['rse'] }],
      });
    if (selection.canceled || selection.filePaths.length !== 1) return { selected: false };

    const selectedPath = selection.filePaths[0];
    const fileName = path.basename(selectedPath);
    if (fileName.length > 255 || path.extname(fileName).toLowerCase() !== '.rse') {
      throw new Error('Selecciona un archivo de copia cifrada con extensión .rse.');
    }
    const importId = randomUUID();
    await uploadBackupFile(importId, selectedPath);
    return { selected: true, importId, fileName };
  });

  ipcMain.handle('ranik:restore-backup', async (event, request) => {
    assertTrustedFrame(event);
    if (!request || typeof request !== 'object'
        || typeof request.importId !== 'string'
        || !documentIdPattern.test(request.importId)
        || typeof request.password !== 'string'
        || request.password.length < 12
        || request.password.length > 256
        || typeof request.fileName !== 'string'
        || path.basename(request.fileName) !== request.fileName
        || request.fileName.length > 255) {
      throw new Error('Los datos seleccionados para restaurar no son válidos.');
    }

    const { importId, password, fileName } = request;
    let prepared;
    let completion;
    let journal;
    let restoreId;
    let backendWasStopped = false;
    try {
      prepared = await backupApiRequest('/api/backups/imports/prepare', 'POST', {
        importId,
        password,
        sourcePath: fileName,
      }, 10 * 60 * 1000);
      restoreId = prepared.operationId;
      completion = {
        path: fileName,
        checksum: prepared.checksum,
        schemaVersion: prepared.schemaVersion,
        startedAt: prepared.startedAt,
      };
      restartingBackend = true;
      backendWasStopped = true;
      if (!await closeBackend()) throw new Error('No fue posible detener Spring Boot de forma segura.');
      journal = await swapRestoredFiles(restoreId);
      await startBackend();
      restartingBackend = false;
      await backupApiRequest(`/api/backups/restores/${restoreId}/complete`, 'POST', completion, 30000);
      journal.status = 'COMMITTED';
      await writeRestoreJournal(restoreTransactionDirectory(restoreId), journal);
      await removeIfExists(restoreTransactionDirectory(restoreId));
      return {
        restored: true,
        safetyBackupCreated: prepared.safetyBackupCreated === true,
      };
    } catch (error) {
      let recoveryError;
      if (journal) {
        try {
          if (backendProcess) await closeBackend();
          await rollbackRestore(restoreId, journal);
          await removeIfExists(restoreTransactionDirectory(restoreId));
        } catch (rollbackError) {
          recoveryError = rollbackError;
        }
      }
      if (backendWasStopped || journal) {
        try {
          restartingBackend = true;
          await startBackend();
          restartingBackend = false;
        } catch (restartError) {
          recoveryError = restartError;
        }
      }
      if (prepared && completion && restoreId && backendProcess) {
        await backupApiRequest(`/api/backups/restores/${restoreId}/failed`, 'POST', {
          completion,
          reason: error instanceof Error ? error.message : 'La restauración no pudo completarse.',
        }, 30000).catch(() => {});
      }
      if (recoveryError) {
        await logRestoreDiagnostic('ENCRYPTED', error, recoveryError);
        throw new Error(
          'No se pudo completar la restauración ni recuperar automáticamente los datos anteriores. '
          + 'No cierres la aplicación y consulta el registro de diagnóstico.',
        );
      }
      const stage = prepared ? 'RESTORE' : 'PREPARE';
      await logRestoreDiagnostic('ENCRYPTED', error, recoveryError);
      throw new Error(restoreUserMessage(error, stage));
    }
  });

  ipcMain.handle('ranik:restore-local-backup', async (event, operationId) => {
    assertTrustedFrame(event);
    if (typeof operationId !== 'string'
        || !documentIdPattern.test(operationId)) {
      throw new Error('La copia local seleccionada no es válida.');
    }
    let prepared;
    let completion;
    let journal;
    let restoreId;
    let backendWasStopped = false;
    try {
      prepared = await backupApiRequest('/api/backups/local-restores/prepare', 'POST', { operationId }, 10 * 60 * 1000);
      restoreId = prepared.operationId;
      completion = {
        path: prepared.sourcePath ?? 'Copia local',
        checksum: prepared.checksum,
        schemaVersion: prepared.schemaVersion,
        startedAt: prepared.startedAt,
      };
      restartingBackend = true;
      backendWasStopped = true;
      if (!await closeBackend()) throw new Error('No fue posible detener Spring Boot de forma segura.');
      journal = await swapRestoredFiles(restoreId);
      await startBackend();
      restartingBackend = false;
      await backupApiRequest(`/api/backups/restores/${restoreId}/complete`, 'POST', completion, 30000);
      journal.status = 'COMMITTED';
      await writeRestoreJournal(restoreTransactionDirectory(restoreId), journal);
      await removeIfExists(restoreTransactionDirectory(restoreId));
      return {
        restored: true,
        safetyBackupCreated: prepared.safetyBackupCreated === true,
      };
    } catch (error) {
      let recoveryError;
      if (journal) {
        try {
          if (backendProcess) await closeBackend();
          await rollbackRestore(restoreId, journal);
          await removeIfExists(restoreTransactionDirectory(restoreId));
        } catch (rollbackError) {
          recoveryError = rollbackError;
        }
      }
      if (backendWasStopped || journal) {
        try {
          restartingBackend = true;
          await startBackend();
          restartingBackend = false;
        } catch (restartError) {
          recoveryError = restartError;
        }
      }
      if (prepared && completion && restoreId && backendProcess) {
        await backupApiRequest(`/api/backups/restores/${restoreId}/failed`, 'POST', {
          completion,
          reason: 'La restauración local no pudo completarse.',
        }, 30000).catch(() => {});
      }
      if (recoveryError) {
        await logRestoreDiagnostic('LOCAL', error, recoveryError);
        throw new Error(
          'No se pudo completar la restauración ni recuperar automáticamente los datos anteriores. '
          + 'No cierres la aplicación y consulta el registro de diagnóstico.',
        );
      }
      await logRestoreDiagnostic('LOCAL', error, recoveryError);
      throw new Error(restoreUserMessage(error, prepared ? 'RESTORE' : 'PREPARE'));
    }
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
    const isAllowedBackupRequest = (target.pathname === '/api/backups' && method === 'GET')
      || (target.pathname === '/api/backups/local' && method === 'POST');

    if (target.origin !== `http://127.0.0.1:${backendPort}`
        || (!isCatalogRoute && !isAllowedInventoryRequest && !isAllowedCustomerRequest
          && !isAllowedOrderRequest && !isAllowedShipmentRequest && !isAllowedPaymentRequest
          && !isAllowedReportRequest && !isAllowedStoreProfileRequest && !isAllowedBackupRequest)) {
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

  ipcMain.handle('ranik:export-document-pdf', async (event, request) => {
    assertTrustedFrame(event);
    if (!request || typeof request !== 'object' || Array.isArray(request)) {
      throw new Error('Solicitud de comprobante inválida.');
    }

    const { type, id } = request;
    if (typeof type !== 'string' || !Object.hasOwn(documentRoutes, type)
        || typeof id !== 'string' || !documentIdPattern.test(id)) {
      throw new Error('El tipo o identificador del comprobante no es válido.');
    }
    const document = documentRoutes[type];

    const response = await fetch(`http://127.0.0.1:${backendPort}${document.path(id)}`, {
      headers: { 'X-Ranik-Session': sessionToken },
      signal: AbortSignal.timeout(20000),
    });
    if (!response.ok) {
      throw new Error(`No fue posible generar el comprobante PDF (HTTP ${response.status}).`);
    }
    const contentType = response.headers.get('content-type')?.split(';', 1)[0];
    if (contentType !== 'application/pdf') {
      throw new Error('El servicio local devolvió un formato de documento no permitido.');
    }
    const bytes = Buffer.from(await response.arrayBuffer());
    if (bytes.length < 8 || bytes.length > maxPdfBytes
        || bytes.subarray(0, 5).toString('ascii') !== '%PDF-'
        || !bytes.includes(Buffer.from('%%EOF', 'ascii'))) {
      throw new Error('El documento PDF está vacío, supera el tamaño permitido o no es válido.');
    }

    const fileName = `ranik-${document.prefix}-${id}.pdf`;
    if (isSmokeTest) {
      const smokePath = path.join(app.getPath('temp'), 'ranik-store-desktop-smoke', 'document-export-probe.pdf');
      let writtenPdf;
      try {
        await writeFile(smokePath, bytes);
        writtenPdf = await readFile(smokePath);
      } finally {
        if (existsSync(smokePath)) await unlink(smokePath);
      }
      if (!writtenPdf.equals(bytes)) throw new Error('El PDF de prueba no se conservó correctamente.');
      return { saved: true };
    }

    const { canceled, filePath } = await dialog.showSaveDialog(mainWindow, {
      title: 'Guardar comprobante PDF',
      defaultPath: path.join(app.getPath('documents'), fileName),
      filters: [{ name: 'Documento PDF', extensions: ['pdf'] }],
    });
    if (canceled || !filePath) return { saved: false };
    await writeFile(filePath, bytes);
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
  if (!mainWindow || mainWindow.isDestroyed()) {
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
  } else {
    mainWindow.setResizable(true);
    mainWindow.setMinimumSize(640, 480);
    mainWindow.setSize(900, 640);
  }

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
  mainWindow.maximize();
  mainWindow.show();
}

async function createLoadingWindow() {
  mainWindow = new BrowserWindow({
    width: 520,
    height: 360,
    resizable: false,
    minimizable: false,
    maximizable: false,
    fullscreenable: false,
    title: 'Ranik Store',
    backgroundColor: '#39332D',
    show: false,
    webPreferences: {
      preload: path.join(sourceDirectory, 'preload.cjs'),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true,
      webSecurity: true,
      allowRunningInsecureContent: false,
    },
  });
  mainWindow.setMenuBarVisibility(false);
  await mainWindow.loadFile(path.join(sourceDirectory, 'splash.html'));
  mainWindow.show();
  mainWindow.center();
}

async function showStartupFailure() {
  if (!mainWindow || mainWindow.isDestroyed()) return;
  await mainWindow.webContents.executeJavaScript(
    "document.getElementById('loading').style.display='none';"
    + "document.getElementById('failure').classList.add('is-visible');",
  );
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
        const inventory = document.querySelector('[data-nav-id="inventory"]');
        const customers = document.querySelector('[data-nav-id="customers"]');
        const orders = document.querySelector('[data-nav-id="orders"]');
        const newOrder = document.querySelector('.sidebar-primary-action');
        const reports = document.querySelector('[data-nav-id="reports"]');
        const settings = document.querySelector('[data-nav-id="settings"]');
        const sidebar = document.querySelector('.sidebar');
        const navList = document.querySelector('.nav-list');
        const actionStyle = newOrder ? getComputedStyle(newOrder) : undefined;
        const placeholders = [...document.querySelectorAll('[data-nav-id]')]
          .filter((item) => !['home', 'catalog', 'inventory', 'customers', 'orders', 'reports', 'settings'].includes(item.dataset.navId));
        if (!home || !catalog || !inventory || !customers || !orders || !newOrder || !reports
            || !settings || !sidebar || !navList
            || inventory.tagName !== 'A' || customers.tagName !== 'A' || orders.tagName !== 'A'
            || newOrder.tagName !== 'A' || newOrder.getAttribute('aria-label') !== 'Agregar Pedido'
            || reports.tagName !== 'A' || settings.tagName !== 'A'
            || (newOrder.compareDocumentPosition(navList) & Node.DOCUMENT_POSITION_FOLLOWING) === 0
            || getComputedStyle(sidebar).backgroundColor !== 'rgb(57, 51, 45)'
            || actionStyle?.backgroundColor !== 'rgb(255, 159, 71)'
            || actionStyle.color !== 'rgb(57, 51, 45)'
            || placeholders.length !== 0) return false;
        home.click();
        await new Promise((resolve) => setTimeout(resolve, 50));
        if (document.querySelector('.topbar h1')?.textContent !== 'Tu gestión'
            || getComputedStyle(home).backgroundColor !== 'rgb(71, 66, 63)'
            || getComputedStyle(home).color !== 'rgb(255, 245, 232)'
            || !document.querySelector('[name="report-period"]')) return false;
        reports.click();
        await new Promise((resolve) => setTimeout(resolve, 50));
        if (reports.getAttribute('aria-current') !== 'page' || location.hash !== '#/reports'
            || document.querySelector('.topbar h1')?.textContent !== 'Dashboard'
            || !document.querySelector('[name="report-kind"]')) return false;
        newOrder.click();
        await new Promise((resolve) => setTimeout(resolve, 50));
        if (location.hash !== '#/orders/new' || document.querySelector('[role="dialog"]')
            || document.querySelector('.topbar h1')?.textContent !== 'Agregar Pedido'
            || !document.querySelector('.order-create-panel')
            || !document.querySelector('[name="order-buyer-name"]')
            || !document.querySelector('[name="order-variant-search"]')) return false;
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
            || !document.querySelector('[name="commercialName"]')
            || ![...document.querySelectorAll('h2')].some((heading) => heading.textContent === 'Copias de seguridad')) return false;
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
            || document.querySelector('.topbar h1')?.textContent !== 'Historial de Pedidos' || !orderSearch) return false;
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
  const backupApiProbe = await mainWindow.webContents.executeJavaScript(`(async () => {
    const request = window.ranik.api.request;
    const history = await request({ path: '/api/backups', method: 'GET' });
    const page = history.status === 200 ? JSON.parse(history.body) : undefined;
    if (!Array.isArray(page?.history)) return false;
    const manual = await request({ path: '/api/backups/local', method: 'POST' });
    const created = manual.status === 200 ? JSON.parse(manual.body) : undefined;
    const forbidden = await request({ path: '/api/backups/automatic', method: 'POST' })
      .then(() => false, () => true);
    return created?.operation === 'LOCAL' && created?.triggerType === 'MANUAL'
      && created?.status === 'SUCCESS' && forbidden;
  })()`, true);
  if (!backupApiProbe) throw new Error('La API protegida de copias locales o su allowlist no respondió correctamente.');
  printSmokeResult('SMOKE_BACKUPS_API', 'ok');
  const reportTypeProbe = await mainWindow.webContents.executeJavaScript(`(async () => {
    location.hash = '#/reports';
    const waitFor = async (test) => {
      for (let attempt = 0; attempt < 50; attempt += 1) {
        if (test()) return true;
        await new Promise((resolve) => setTimeout(resolve, 100));
      }
      return false;
    };
    if (!await waitFor(() => document.querySelector('[name="report-kind"]'))) {
      return 'No se abrió el selector de reportes.';
    }
    const selector = document.querySelector('[name="report-kind"]');
    const expectedSummaries = {
      sales: 'Total vendido',
      receipts: 'Dinero recibido',
      receivables: 'Saldo pendiente',
      inventory: 'Variantes',
    };
    const exportButtonSizes = [];
    for (const kind of ['receipts', 'receivables', 'inventory', 'sales']) {
      Object.getOwnPropertyDescriptor(HTMLSelectElement.prototype, 'value').set.call(selector, kind);
      selector.dispatchEvent(new Event('change', { bubbles: true }));
      if (!await waitFor(() => document.querySelector('[name="report-kind"]')?.value === kind)) {
        return 'La pantalla dejó de responder al cambiar a ' + kind + '.';
      }
      if (!await waitFor(() => {
        const page = document.querySelector('.reports-page');
        return page && (page.querySelector('[role="alert"]')
          || page.querySelector('.report-summary')?.textContent.includes(expectedSummaries[kind]));
      })) {
        return 'El reporte ' + kind + ' no terminó de cargar.';
      }
      const reportError = document.querySelector('.reports-page [role="alert"]');
      if (reportError) return 'Error al cargar ' + kind + ': ' + reportError.textContent;
      if (!document.querySelector('.report-table-card')) {
        return 'La pantalla de reportes quedó en blanco al cambiar a ' + kind + '.';
      }
      if (!await waitFor(() => {
        const button = document.querySelector('.reports-toolbar > button');
        return button && !button.disabled && button.textContent.trim() === 'Exportar CSV';
      })) {
        return 'El botón Exportar CSV no quedó listo para ' + kind + '.';
      }
      const exportButton = document.querySelector('.reports-toolbar > button');
      const bounds = exportButton?.getBoundingClientRect();
      const toolbarBounds = document.querySelector('.reports-toolbar')?.getBoundingClientRect();
      if (!bounds || !toolbarBounds) return 'No se encontró el botón Exportar CSV para ' + kind + '.';
      exportButtonSizes.push({
        x: Math.round(bounds.x - toolbarBounds.x),
        y: Math.round(bounds.y - toolbarBounds.y),
        width: Math.round(bounds.width),
        height: Math.round(bounds.height),
      });
    }
    if (exportButtonSizes.some((size) => size.x !== exportButtonSizes[0].x
        || size.y !== exportButtonSizes[0].y
        || size.width !== exportButtonSizes[0].width
        || size.height !== exportButtonSizes[0].height)) {
      return 'El botón Exportar CSV cambió de tamaño o alineación entre tipos de reporte: '
        + JSON.stringify(exportButtonSizes);
    }
    return true;
  })()`, true);
  if (reportTypeProbe !== true) {
    throw new Error(`El smoke test del cambio entre tipos de reporte falló: ${reportTypeProbe}`);
  }
  const paymentUiProbe = await mainWindow.webContents.executeJavaScript(`(async () => {
    const request = window.ranik.api.request;
    const suffix = Date.now();
    const waitFor = async (test) => {
      for (let attempt = 0; attempt < 50; attempt += 1) {
        if (test()) return true;
        await new Promise((resolve) => setTimeout(resolve, 100));
      }
      return false;
    };
    const setInputValue = (input, value) => {
      const prototype = input instanceof HTMLTextAreaElement
        ? HTMLTextAreaElement.prototype
        : HTMLInputElement.prototype;
      Object.getOwnPropertyDescriptor(prototype, 'value').set.call(input, value);
      input.dispatchEvent(new Event('input', { bubbles: true }));
      input.dispatchEvent(new Event('change', { bubbles: true }));
    };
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
    location.hash = '#/catalog/products/' + product.id + '/variants';
    const newVariantButton = await waitFor(() => [...document.querySelectorAll('button')]
      .find((button) => button.textContent.includes('Nueva variante')));
    if (!newVariantButton) return 'No se abrió la pantalla de variantes para probar el stock mínimo.';
    [...document.querySelectorAll('button')]
      .find((button) => button.textContent.includes('Nueva variante')).click();
    if (!await waitFor(() => document.querySelector('[name="variant-minimum-stock"]'))) {
      return 'No se abrió el formulario para crear una variante.';
    }
    const minimumStockInput = document.querySelector('[name="variant-minimum-stock"]');
    if (minimumStockInput.value !== '') return 'El stock mínimo de una variante nueva no empezó vacío.';
    setInputValue(minimumStockInput, '5');
    if (!await waitFor(() => minimumStockInput.value === '5')) {
      return 'No se pudo escribir directamente el stock mínimo 5.';
    }
    setInputValue(minimumStockInput, '0');
    setInputValue(document.querySelector('[name="variant-sku"]'), 'SMOKE-UI-' + suffix);
    setInputValue(document.querySelector('[name="variant-weight"]'), '250');
    setInputValue(document.querySelector('[name="variant-price"]'), '23000');
    [...document.querySelectorAll('[role="dialog"] button')]
      .find((button) => button.textContent.trim() === 'Crear variante').click();
    if (!await waitFor(() => [...document.querySelectorAll('.variants-table tbody tr')]
      .some((row) => row.cells[0].textContent.trim() === 'SMOKE-UI-' + suffix
        && row.cells[4].textContent.trim() === '0'))) {
      return 'No se guardó una variante nueva con stock mínimo cero.';
    }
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
    location.hash = '#/orders/new';
    if (!await waitFor(() => document.querySelector('[name="order-buyer-name"]'))) {
      return 'No se abrió el formulario de nuevo pedido.';
    }
    setInputValue(document.querySelector('[name="order-buyer-name"]'), 'Comprador de cantidades ' + suffix);
    setInputValue(document.querySelector('[name="order-recipient-name"]'), 'Receptor de cantidades');
    setInputValue(document.querySelector('#order-delivery-address'), 'Dirección de cantidades');
    setInputValue(document.querySelector('[name="order-variant-search"]'), variant.sku);
    if (!await waitFor(() => [...document.querySelectorAll('.order-variant-option')]
      .some((row) => row.textContent.includes(variant.sku)))) {
      return 'No se encontró la variante en el formulario de pedidos.';
    }
    [...document.querySelectorAll('.order-variant-option')]
      .find((row) => row.textContent.includes(variant.sku))
      .querySelector('button').click();
    if (!await waitFor(() => document.querySelector('.order-quantity'))) {
      return 'No se añadió la variante al pedido.';
    }
    const orderQuantityInput = document.querySelector('.order-quantity');
    if (orderQuantityInput.value !== '') return 'La cantidad de un nuevo producto no empezó vacía.';
    setInputValue(orderQuantityInput, '5');
    if (!await waitFor(() => orderQuantityInput.value === '5')) {
      return 'Escribir 5 en la cantidad del pedido no produjo exactamente 5.';
    }
    for (const invalidQuantity of ['5x', '-5', '5.5']) {
      setInputValue(orderQuantityInput, invalidQuantity);
      if (!await waitFor(() => orderQuantityInput.value === '5')) {
        return 'El campo de cantidad del pedido aceptó letras, signos o decimales.';
      }
    }
    setInputValue(orderQuantityInput, '2147483648');
    [...document.querySelectorAll('.order-create-panel button')]
      .find((button) => button.textContent.trim() === 'Crear pedido').click();
    if (!await waitFor(() => document.querySelector('.order-create-panel [role="alert"]')
      ?.textContent.includes('cantidad entera mayor que cero'))) {
      return 'No se rechazó una cantidad de pedido fuera del límite permitido.';
    }
    setInputValue(orderQuantityInput, '5');
    [...document.querySelectorAll('.order-create-panel button')]
      .find((button) => button.textContent.trim() === 'Crear pedido').click();
    if (!await waitFor(() => location.hash !== '#/orders/new')) {
      return 'No se pudo guardar el pedido usado para validar la cantidad.';
    }
    const quantityOrderResponse = await request({
      path: '/api/orders?search=' + encodeURIComponent('Comprador de cantidades ' + suffix) + '&page=0&size=10',
      method: 'GET',
    });
    const quantityOrders = quantityOrderResponse.status === 200
      ? JSON.parse(quantityOrderResponse.body).content : [];
    if (quantityOrders.length !== 1) return 'No se encontró el pedido creado desde la interfaz.';
    const quantityOrder = quantityOrders[0];
    const quantityOrderDetailResponse = await request({
      path: '/api/orders/' + quantityOrder.id,
      method: 'GET',
    });
    const quantityOrderDetail = quantityOrderDetailResponse.status === 200
      ? JSON.parse(quantityOrderDetailResponse.body) : undefined;
    if (quantityOrderDetail?.items?.[0]?.quantity !== 5) {
      return 'La cantidad 5 no se conservó correctamente en el pedido.';
    }
    location.hash = '#/orders/' + quantityOrder.id;
    if (!await waitFor(() => document.querySelector('[role="dialog"]') === null
      && [...document.querySelectorAll('button')].some((button) => button.textContent.trim() === 'Cancelar pedido'))) {
      return 'El detalle del pedido no mostró la opción de cancelación.';
    }
    [...document.querySelectorAll('button')]
      .find((button) => button.textContent.trim() === 'Cancelar pedido').click();
    if (!await waitFor(() => document.querySelector('#order-cancel-reason'))) {
      return 'No se abrió el campo del motivo de cancelación.';
    }
    const cancelReason = document.querySelector('#order-cancel-reason');
    cancelReason.focus();
    setInputValue(cancelReason, 'Cliente desistió antes de confirmar');
    if (!await waitFor(() => cancelReason.value === 'Cliente desistió antes de confirmar'
      && document.activeElement === cancelReason)) {
      return 'El campo del motivo perdió el foco o no conservó el texto escrito.';
    }
    [...document.querySelectorAll('[role="dialog"] button')]
      .find((button) => button.textContent.trim() === 'Revisar cancelación').click();
    if (!await waitFor(() => [...document.querySelectorAll('[role="dialog"] button')]
      .some((button) => button.textContent.trim() === 'Confirmar cancelación'))) {
      return 'No se solicitó confirmación antes de cancelar el pedido.';
    }
    [...document.querySelectorAll('[role="dialog"] button')]
      .find((button) => button.textContent.trim() === 'Confirmar cancelación').click();
    if (!await waitFor(() => document.body.textContent.includes('Pedido cancelado.'))) {
      return 'No se confirmó la cancelación del pedido desde la interfaz.';
    }
    const cancelledOrderResponse = await request({ path: '/api/orders/' + quantityOrder.id, method: 'GET' });
    const cancelledOrder = cancelledOrderResponse.status === 200
      ? JSON.parse(cancelledOrderResponse.body) : undefined;
    if (cancelledOrder?.status !== 'CANCELADO'
        || cancelledOrder.shipment !== null
        || !cancelledOrder.history.some((entry) => entry.reason === 'Cliente desistió antes de confirmar')) {
      return 'La cancelación no conservó el estado, el pedido sin envío o el motivo.';
    }
    location.hash = '#/inventory';
    if (!await waitFor(() => document.querySelector('[name="inventory-search"]'))) {
      return 'No se pudo abrir la búsqueda del inventario.';
    }
    setInputValue(document.querySelector('[name="inventory-search"]'), variant.sku);
    const inventoryRow = () => [...document.querySelectorAll('.inventory-table tbody tr')]
      .find((row) => row.textContent.includes(variant.sku));
    if (!await waitFor(() => inventoryRow())) return 'La variante nueva no apareció en Inventario.';
    const entryButton = [...inventoryRow().querySelectorAll('button')]
      .find((button) => button.textContent.trim() === 'Agregar unidades');
    if (!entryButton) return 'No se encontró la acción visible para registrar una entrada.';
    entryButton.click();
    if (!await waitFor(() => document.querySelector('[name="inventory-movement-quantity"]'))) {
      return 'No se abrió el formulario de entrada.';
    }
    const quantityInput = document.querySelector('[name="inventory-movement-quantity"]');
    const inventoryReasonInput = document.querySelector('[name="inventory-movement-reason"]');
    setInputValue(inventoryReasonInput, 'Existencias iniciales de prueba');
    const continueButton = () => [...document.querySelectorAll('[role="dialog"] button')]
      .find((button) => button.textContent.trim() === 'Continuar');
    for (const invalidQuantity of ['-1', '1.5', 'abc']) {
      setInputValue(quantityInput, invalidQuantity);
      if (!await waitFor(() => quantityInput.value === '')) {
        return 'El campo de movimiento aceptó caracteres que no son dígitos.';
      }
    }
    for (const invalidQuantity of ['0', '-1']) {
      setInputValue(quantityInput, invalidQuantity);
      continueButton().click();
      if (!await waitFor(() => document.querySelector('.field-error')
        ?.textContent.includes('mayor que cero'))) {
        return 'Se aceptó una entrada con cantidad cero o negativa.';
      }
      if ([...document.querySelectorAll('[role="dialog"] button')]
        .some((button) => button.textContent.trim() === 'Confirmar entrada')) {
        return 'Una cantidad inválida llegó a la confirmación.';
      }
    }
    setInputValue(quantityInput, '2147483648');
    continueButton().click();
    if (!await waitFor(() => document.querySelector('.field-error')
      ?.textContent.includes('máximo admitido'))) {
      return 'No se rechazó una entrada que supera el máximo de existencias.';
    }
    setInputValue(quantityInput, '3');
    continueButton().click();
    const confirmEntry = await waitFor(() => [...document.querySelectorAll('[role="dialog"] button')]
      .find((button) => button.textContent.trim() === 'Confirmar entrada'));
    if (!confirmEntry) return 'No se solicitó confirmación antes de registrar la entrada.';
    [...document.querySelectorAll('[role="dialog"] button')]
      .find((button) => button.textContent.trim() === 'Confirmar entrada').click();
    if (!await waitFor(() => {
      const row = inventoryRow();
      return row && row.cells[2].textContent.trim() === '3' && row.cells[4].textContent.trim() === '3';
    })) {
      return 'La entrada no actualizó las existencias físicas y disponibles.';
    }
    if (!document.body.textContent.includes('Entrada de existencias registrada.')) {
      return 'No se mostró el resultado de la entrada de existencias.';
    }
    const movementResponse = await request({
      path: '/api/inventory/variants/' + variant.id + '/movements?page=0&size=10',
      method: 'GET',
    });
    const movementPage = movementResponse.status === 200 ? JSON.parse(movementResponse.body) : undefined;
    if (movementPage?.content?.[0]?.type !== 'RECEIPT'
        || movementPage.content[0].balanceAfter !== 3) {
      return 'La entrada no quedó registrada en el historial de movimientos.';
    }
    location.hash = '#/orders/' + order.id;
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
    [...document.querySelectorAll('button')]
      .find((button) => button.textContent.trim() === 'Cancelar pedido').click();
    if (!await waitFor(() => document.querySelector('#order-cancel-reason'))) {
      return 'No se abrió la cancelación para comprobar el rechazo con pagos recibidos.';
    }
    setInputValue(document.querySelector('#order-cancel-reason'), 'Prueba de pago recibido');
    [...document.querySelectorAll('[role="dialog"] button')]
      .find((button) => button.textContent.trim() === 'Revisar cancelación').click();
    if (!await waitFor(() => [...document.querySelectorAll('[role="dialog"] button')]
      .some((button) => button.textContent.trim() === 'Confirmar cancelación'))) {
      return 'No se solicitó confirmación para el pedido con pagos recibidos.';
    }
    [...document.querySelectorAll('[role="dialog"] button')]
      .find((button) => button.textContent.trim() === 'Confirmar cancelación').click();
    if (!await waitFor(() => document.querySelector('[role="dialog"] [role="alert"]')
      ?.textContent.includes('No se puede cancelar un pedido con pagos recibidos.'))) {
      return 'El rechazo de cancelación por pagos recibidos no se explicó en la interfaz.';
    }
    const paidOrderResponse = await request({ path: '/api/orders/' + order.id, method: 'GET' });
    if (paidOrderResponse.status !== 200 || JSON.parse(paidOrderResponse.body).status !== 'RECIBIDO') {
      return 'Un pedido con pagos recibidos cambió de estado al intentar cancelarlo.';
    }
    document.querySelector('[role="dialog"] [aria-label="Cerrar diálogo"]').click();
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
    const orderPdf = await window.ranik.exportDocumentPdf('order', order.id);
    const paymentPdf = await window.ranik.exportDocumentPdf('payment', paymentId);
    if (!orderPdf.saved || !paymentPdf.saved) {
      return 'No se pudieron generar y guardar los comprobantes PDF de pedido y pago.';
    }
    const confirmedResponse = await request({
      path: '/api/orders/' + order.id + '/confirm',
      method: 'POST',
    });
    if (confirmedResponse.status !== 200) return 'No se pudo confirmar el pedido para generar el resumen de entrega.';
    const shipmentId = JSON.parse(confirmedResponse.body).shipment?.id;
    if (!shipmentId) return 'La confirmación no devolvió el envío para el resumen de entrega.';
    const deliveryPdf = await window.ranik.exportDocumentPdf('delivery', shipmentId);
    if (!deliveryPdf.saved) return 'No se pudo generar y guardar el resumen de entrega PDF.';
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
  printSmokeResult('SMOKE_ORDER_QUANTITIES', 'ok');
  printSmokeResult('SMOKE_ORDER_CANCELLATION', 'ok');
  printSmokeResult('SMOKE_INVENTORY_ENTRY', 'ok');
  printSmokeResult('SMOKE_DOCUMENTS_PDF', 'ok');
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
  const invalidDocumentRequestRejected = await mainWindow.webContents.executeJavaScript(`(async () => {
    try {
      await window.ranik.exportDocumentPdf('toString', '00000000-0000-0000-0000-000000000000');
      return false;
    } catch {
      return true;
    }
  })()`, true);
  if (!invalidDocumentRequestRejected) throw new Error('El puente PDF aceptó un tipo de documento no permitido.');
  printSmokeResult('SMOKE_CUSTOMERS_API', 'ok');
  printSmokeResult('SMOKE_INVENTORY_API', 'ok');
  printSmokeResult('SMOKE_ORDERS_API', 'ok');
  printSmokeResult('SMOKE_PAYMENTS_API', 'ok');
  printSmokeResult('SMOKE_REPORTS_API', 'ok');
  printSmokeResult('SMOKE_API_ALLOWLIST', 'ok');
  const isolatedBridge = await mainWindow.webContents.executeJavaScript(
    "typeof require === 'undefined' && typeof process === 'undefined' && " +
      "Object.keys(window.ranik).sort().join(',') === " +
    "'api,exportDocumentPdf,exportEncryptedBackup,exportReportCsv,getAutomaticBackupTaskStatus,getStoreLogo,openStartupDiagnostics,ping,restoreBackup,restoreLocalBackup,retryStartup,selectBackupForRestore,selectStoreLogo'",
    true,
  );
  if (!isolatedBridge) throw new Error('El renderer expone capacidades que deberían permanecer en Electron Main.');
  printSmokeResult('SMOKE_API_BRIDGE', 'ok');
  if (!mainWindow.isMaximized()) throw new Error('La ventana de inicio no se abrió maximizada.');
  mainWindow.minimize();
  if (!mainWindow.isMinimized()) throw new Error('La ventana no pudo minimizarse.');
  mainWindow.restore();
  if (!mainWindow.isMaximized()) throw new Error('La ventana no pudo restaurarse a su estado maximizado.');
  const backupProbe = await mainWindow.webContents.executeJavaScript(`(async () => {
    const password = 'SmokeBackupPassword!123';
    const exported = await window.ranik.exportEncryptedBackup(password);
    if (!exported.saved) return 'No se exportó la copia cifrada.';
    const selected = await window.ranik.selectBackupForRestore();
    if (!selected.selected || !selected.importId || !selected.fileName) {
      return 'No se pudo seleccionar la copia cifrada de prueba.';
    }
    const wrongPasswordRejected = await window.ranik.restoreBackup({
      importId: selected.importId,
      password: 'Incorrect-Smoke-Password!',
      fileName: selected.fileName,
    }).then(() => false, (error) => error.message.includes('Verifica la contraseña'));
    if (!wrongPasswordRejected) return 'No se rechazó la contraseña incorrecta de la copia.';
    const serviceStillAvailable = await window.ranik.api.request({
      path: '/api/backups',
      method: 'GET',
    });
    if (serviceStillAvailable.status !== 200) return 'El backend no siguió disponible tras rechazar la contraseña.';
    const restored = await window.ranik.restoreBackup({
      importId: selected.importId,
      password,
      fileName: selected.fileName,
    });
    if (!restored.restored || !restored.safetyBackupCreated) {
      return 'No se completó la restauración de prueba o faltó la copia previa.';
    }
    const localCreated = await window.ranik.api.request({
      path: '/api/backups/local',
      method: 'POST',
    });
    if (localCreated.status !== 200) return 'No se pudo crear la copia local de prueba.';
    const localEntry = JSON.parse(localCreated.body);
    if (localEntry.status !== 'SUCCESS') return 'La copia local de prueba no quedó completada.';
    const localRestored = await window.ranik.restoreLocalBackup(localEntry.id);
    if (!localRestored.restored || !localRestored.safetyBackupCreated) {
      return 'No se completó la restauración local de prueba o faltó la copia previa.';
    }
    const history = await window.ranik.api.request({ path: '/api/backups', method: 'GET' });
    const data = history.status === 200 ? JSON.parse(history.body) : undefined;
    return data?.history?.some((entry) => entry.operation === 'RESTORE' && entry.status === 'SUCCESS')
      ? true
      : 'El historial no registró la restauración completada.';
  })()`, true);
  if (backupProbe !== true) throw new Error(`El smoke test de copias cifradas falló: ${backupProbe}`);
  printSmokeResult('SMOKE_BACKUP_RESTORE', 'ok');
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
    await createLoadingWindow();
    registerIpcHandlers();
    await recoverInterruptedRestores();
    await startBackend();
    try {
      automaticBackupTaskStatus = await registerAutomaticBackupTask();
    } catch (error) {
      const state = classifyAutomaticBackupTaskError(error);
      automaticBackupTaskStatus = {
        state,
        message: state === 'PERMISSION_ERROR'
          ? 'Windows no permitió programar la copia diaria para esta cuenta. Las copias manuales siguen disponibles.'
          : 'La configuración de la copia diaria no se pudo validar. Las copias manuales siguen disponibles.',
      };
      await logAutomaticBackupTaskError(error, automaticBackupTaskStatus.state);
      process.stderr.write(
        `No se pudo programar la copia diaria [${automaticBackupTaskStatus.state}]: `
        + `${error instanceof Error ? error.message : String(error)}\n`,
      );
    }
    const rendererUrl = isProductionMode
      ? `http://127.0.0.1:${backendPort}/`
      : await createDevelopmentServer();
    await createMainWindow(rendererUrl);
    if (['PERMISSION_ERROR', 'CONFIGURATION_ERROR'].includes(automaticBackupTaskStatus.state) && !isSmokeTest) {
      const permissionError = automaticBackupTaskStatus.state === 'PERMISSION_ERROR';
      await dialog.showMessageBox(mainWindow, {
        type: 'warning',
        title: permissionError ? 'Error de permisos para copias automáticas' : 'Error de configuración de copias',
        message: permissionError
          ? 'Windows no permitió programar la copia automática diaria para esta cuenta.'
          : 'Ranik Store no pudo configurar la copia automática diaria.',
        detail: 'Puedes crear copias manuales desde Configuración. El diagnóstico técnico quedó guardado.',
        buttons: ['Continuar'],
        defaultId: 0,
      });
    }
    if (isSmokeTest) await runSmokeChecks();
  } catch (error) {
    const message = error instanceof Error ? error.message : 'Error de inicio desconocido.';
    if (expectsJavaFailure) {
      printSmokeResult('SMOKE_BACKEND_UNAVAILABLE', 'handled');
      await requestApplicationQuit();
      return;
    }
    process.stderr.write(`No se pudo iniciar Ranik Store: ${message}\n`);
    try {
      await appendFile(
        path.join(applicationDataDirectory(), 'diagnostics.log'),
        `${new Date().toISOString()} [STARTUP] ${error instanceof Error ? error.stack ?? error.message : String(error)}\n`,
        'utf8',
      );
    } catch {
      // Mantener el error comprensible en la pantalla no depende del registro.
    }
    if (isSmokeTest) {
      await requestApplicationQuit();
      return;
    }
    await showStartupFailure();
  }
});

app.on('activate', () => {
  if (BrowserWindow.getAllWindows().length === 0 && startupComplete) app.quit();
});
