import assert from 'node:assert/strict';
import { EventEmitter } from 'node:events';
import { PassThrough } from 'node:stream';
import { mkdtemp, rm } from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import test from 'node:test';
import {
  automaticBackupTaskName,
  classifyAutomaticBackupTaskError,
  createAutomaticBackupTaskXml,
  registerAutomaticBackupTask,
  verifyAutomaticBackupTaskXml,
} from '../src/automatic-backup-task.mjs';

function taskSettings() {
  return {
    taskUser: 'LOCAL\\seller',
    java: 'C:\\Program Files\\Java\\bin\\java.exe',
    jar: 'C:\\Program Files\\Ranik Store\\backend.jar',
    databaseUrl: 'jdbc:sqlite:C:/Users/seller/AppData/Local/Ranik Store/ranik-store.db',
    mediaDirectory: 'C:\\Users\\seller\\AppData\\Local\\Ranik Store\\store-media',
    backupDirectory: 'C:\\Users\\seller\\AppData\\Local\\Ranik Store\\backups',
    diagnosticLog: 'C:\\Users\\seller\\AppData\\Local\\Ranik Store\\automatic-backup.log',
    workingDirectory: 'C:\\Program Files\\Ranik Store',
  };
}

function registeredTaskXml(settings) {
  const created = createAutomaticBackupTaskXml({
    ...settings,
    startDate: '2026-12-03',
  });
  return created.replace(
    '<UserId>LOCAL\\seller</UserId>',
    '<UserId>S-1-5-21-100</UserId>',
  );
}

function fakeSpawn(expectedXml, calls) {
  return (_executable, args) => {
    calls.push(args);
    const child = new EventEmitter();
    child.stdout = new PassThrough();
    child.stderr = new PassThrough();
    child.stdout.setEncoding = () => {};
    child.stderr.setEncoding = () => {};
    setImmediate(() => {
      if (args[0] === '/Query') child.stdout.end(expectedXml);
      else child.stdout.end('SUCCESS: The scheduled task was created.');
      child.stderr.end();
      child.emit('close', 0);
    });
    return child;
  };
}

test('creates a least-privilege task for the current interactive user', () => {
  const xml = createAutomaticBackupTaskXml({
    ...taskSettings(),
    startDate: '2026-12-03',
  });

  assert.match(xml, /<LogonType>InteractiveToken<\/LogonType>/);
  assert.match(xml, /<RunLevel>LeastPrivilege<\/RunLevel>/);
  assert.match(xml, /<StartWhenAvailable>true<\/StartWhenAvailable>/);
  assert.match(xml, /<DaysInterval>1<\/DaysInterval>/);
  assert.match(xml, /--ranik\.maintenance-backup/);
  assert.match(xml, /--logging\.file\.name=/);
  assert.match(xml, /--logging\.config=classpath:logback-maintenance\.xml/);
  assert.doesNotMatch(xml, /<Password>/);
});

test('updates the same task and confirms its registered action', async (context) => {
  const settings = taskSettings();
  const directory = await mkdtemp(path.join(os.tmpdir(), 'ranik-task-test-'));
  context.after(() => rm(directory, { recursive: true, force: true }));
  const calls = [];
  const runner = fakeSpawn(registeredTaskXml(settings), calls);

  for (let attempt = 0; attempt < 2; attempt += 1) {
    const result = await registerAutomaticBackupTask({
      ...settings,
      applicationDataDirectory: directory,
      now: new Date('2026-12-03T08:00:00.000'),
      spawnProcess: runner,
    });
    assert.equal(result.taskName, automaticBackupTaskName);
  }

  const createCalls = calls.filter((args) => args[0] === '/Create');
  assert.equal(createCalls.length, 2);
  assert.deepEqual(createCalls.map((args) => args[2]), [
    automaticBackupTaskName,
    automaticBackupTaskName,
  ]);
  assert.ok(createCalls.every((args) => args.includes('/F')));
  assert.equal(calls.filter((args) => args[0] === '/Query').length, 2);
});

test('rejects a registered task with an unexpected action or logon mode', () => {
  const settings = taskSettings();
  const xml = registeredTaskXml(settings);

  assert.throws(() => verifyAutomaticBackupTaskXml(
    xml.replace('<LogonType>InteractiveToken</LogonType>', '<LogonType>S4U</LogonType>'),
    settings,
  ));
  assert.throws(() => verifyAutomaticBackupTaskXml(
    xml.replace('java.exe', 'other.exe'),
    settings,
  ));
});

test('accepts Windows XML that omits default task settings', () => {
  const settings = taskSettings();
  const xml = registeredTaskXml(settings)
    .replace('<RunLevel>LeastPrivilege</RunLevel>', '')
    .replaceAll('<Enabled>true</Enabled>', '');

  assert.doesNotThrow(() => verifyAutomaticBackupTaskXml(xml, settings));
});

test('classifies Windows access-denied errors separately', () => {
  assert.equal(
    classifyAutomaticBackupTaskError({ message: 'ERROR: Access is denied.' }),
    'PERMISSION_ERROR',
  );
  assert.equal(
    classifyAutomaticBackupTaskError({ output: 'Error: Acceso denegado.' }),
    'PERMISSION_ERROR',
  );
  assert.equal(
    classifyAutomaticBackupTaskError({ message: 'Invalid task XML.' }),
    'CONFIGURATION_ERROR',
  );
});
