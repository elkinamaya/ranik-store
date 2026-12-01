import assert from 'node:assert/strict';
import { spawn, execFileSync } from 'node:child_process';
import { createRequire } from 'node:module';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const projectRoot = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../..');
const require = createRequire(path.join(projectRoot, 'package.json'));
const electronBinary = require('electron');
const mainFile = path.join(projectRoot, 'desktop', 'src', 'main.mjs');

function runElectron(args, expectedResult, { hold = false } = {}) {
  const electronEnvironment = { ...process.env };
  // Electron inherits these flags in this execution environment; unset them so
  // the child starts its desktop runtime instead of Node's compatibility mode.
  delete electronEnvironment.ELECTRON_RUN_AS_NODE;
  delete electronEnvironment.ELECTRON_NO_ATTACH_CONSOLE;
  const child = spawn(electronBinary, [mainFile, ...args], {
    cwd: projectRoot,
    env: electronEnvironment,
    windowsHide: false,
    stdio: ['ignore', 'pipe', 'pipe'],
  });

  return new Promise((resolve, reject) => {
    let stdout = '';
    let stderr = '';
    let backendPid;
    const timeout = setTimeout(() => {
      child.kill();
      reject(new Error(`Electron excedió el límite. stdout:\n${stdout}\nstderr:\n${stderr}`));
    }, 60000);

    child.stdout.setEncoding('utf8');
    child.stderr.setEncoding('utf8');
    child.stdout.on('data', (chunk) => {
      stdout += chunk;
      const match = /SMOKE_BACKEND_PID=(\d+)/.exec(stdout);
      if (match) backendPid = Number(match[1]);
    });
    child.stderr.on('data', (chunk) => { stderr += chunk; });
    child.once('error', (error) => {
      clearTimeout(timeout);
      reject(error);
    });

    if (hold) {
      const poll = setInterval(() => {
        if (stdout.includes(`${expectedResult}\n`)) {
          clearInterval(poll);
          if (!backendPid) {
            clearTimeout(timeout);
            child.kill();
            reject(new Error(`No se reportó PID de Spring Boot.\n${stdout}\n${stderr}`));
            return;
          }
          child.kill();
          child.once('close', async () => {
            clearTimeout(timeout);
            try {
              await assertProcessStopped(backendPid);
              resolve({ stdout, stderr, backendPid });
            } catch (error) {
              reject(error);
            }
          });
        }
      }, 100);
    }

    child.once('close', async (code) => {
      if (hold) return;
      clearTimeout(timeout);
      try {
        assert.equal(code, 0, `Electron terminó con código ${code}.\n${stdout}\n${stderr}`);
        assert.ok(stdout.includes(`${expectedResult}\n`), `Falta ${expectedResult}.\n${stdout}\n${stderr}`);
        if (expectedResult === 'SMOKE_RENDERER=ok') {
          assert.ok(stdout.includes('SMOKE_INVENTORY_ENTRY=ok\n'), `No se verificó la entrada de inventario desde la interfaz.\n${stdout}\n${stderr}`);
          assert.ok(stdout.includes('SMOKE_DOCUMENTS_PDF=ok\n'), `No se verificó la exportación de PDF.\n${stdout}\n${stderr}`);
          assert.ok(stdout.includes('SMOKE_ORDER_QUANTITIES=ok\n'), `No se verificó la captura de cantidades de pedidos.\n${stdout}\n${stderr}`);
          assert.ok(stdout.includes('SMOKE_ORDER_CANCELLATION=ok\n'), `No se verificó la cancelación desde la interfaz.\n${stdout}\n${stderr}`);
          assert.ok(backendPid, `No se recibió el PID Java.\n${stdout}`);
          await assertProcessStopped(backendPid);
        }
        resolve({ stdout, stderr, backendPid });
      } catch (error) {
        reject(error);
      }
    });
  });
}

function isProcessRunning(pid) {
  const result = execFileSync('tasklist.exe', ['/FI', `PID eq ${pid}`, '/FO', 'CSV', '/NH'], {
    encoding: 'utf8',
    windowsHide: true,
  });
  return result.includes(`"${pid}"`);
}

async function assertProcessStopped(pid) {
  const deadline = Date.now() + 10000;
  while (Date.now() < deadline) {
    if (!isProcessRunning(pid)) return;
    await new Promise((resolve) => setTimeout(resolve, 200));
  }
  throw new Error(`El proceso Java ${pid} quedó activo después de cerrar Electron.`);
}

try {
  const dev = await runElectron(['--smoke-test'], 'SMOKE_RENDERER=ok');
  console.log(`Modo desarrollo: React llamó al endpoint REST y Java ${dev.backendPid} terminó ordenadamente.`);

  const production = await runElectron(['--production', '--smoke-test'], 'SMOKE_RENDERER=ok');
  console.log(`Modo producción: Spring Boot sirvió React y Java ${production.backendPid} terminó ordenadamente.`);

  const unavailable = await runElectron(
    ['--smoke-test', '--smoke-test-java-unavailable'],
    'SMOKE_BACKEND_UNAVAILABLE=handled',
  );
  console.log(`Java no disponible: error manejado; detalle: ${unavailable.stderr.trim().split('\n').at(-1) ?? 'ver salida de Electron'}.`);

  const abrupt = await runElectron(
    ['--production', '--smoke-test', '--smoke-test-hold'],
    'SMOKE_RENDERER=ok',
    { hold: true },
  );
  console.log(`Cierre abrupto de Electron: el backend Java ${abrupt.backendPid} detectó EOF y terminó.`);
  console.log('Todas las comprobaciones de escritorio terminaron correctamente.');
} catch (error) {
  console.error(error);
  process.exitCode = 1;
}
