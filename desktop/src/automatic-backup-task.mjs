import { spawn } from 'node:child_process';
import { mkdir, unlink, writeFile } from 'node:fs/promises';
import path from 'node:path';

export const automaticBackupTaskName = 'Ranik Store Automatic Backup';

export class AutomaticBackupTaskError extends Error {
  constructor(message, output = '', cause) {
    super(message, { cause });
    this.name = 'AutomaticBackupTaskError';
    this.output = output;
  }
}

function escapeXml(value) {
  return value
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&apos;');
}

function quoteTaskArgument(value) {
  return `"${value.replaceAll('"', '\\"')}"`;
}

function extractXmlValue(xml, name) {
  const match = new RegExp(`<${name}>([\\s\\S]*?)</${name}>`).exec(xml);
  if (!match) return undefined;
  return match[1]
    .replaceAll('&quot;', '"')
    .replaceAll('&apos;', "'")
    .replaceAll('&lt;', '<')
    .replaceAll('&gt;', '>')
    .replaceAll('&amp;', '&')
    .trim();
}

function normalizeExecutable(value) {
  return value.replace(/^"(.*)"$/, '$1').replaceAll('/', '\\').toLocaleLowerCase('en-US');
}

export function createAutomaticBackupTaskXml({
  taskUser,
  java,
  jar,
  databaseUrl,
  mediaDirectory,
  backupDirectory,
  diagnosticLog,
  workingDirectory,
  startDate,
}) {
  const argumentsValue = [
    '-jar',
    quoteTaskArgument(jar),
    '--ranik.maintenance-backup',
    quoteTaskArgument(`--spring.datasource.url=${databaseUrl}`),
    quoteTaskArgument('--spring.datasource.driver-class-name=org.sqlite.JDBC'),
    quoteTaskArgument(`--ranik.store-profile.media-directory=${mediaDirectory}`),
    quoteTaskArgument(`--ranik.backup.directory=${backupDirectory}`),
    quoteTaskArgument(`--logging.file.name=${diagnosticLog}`),
    '--logging.config=classpath:logback-maintenance.xml',
    '--logging.level.root=INFO',
  ].join(' ');

  return `<?xml version="1.0" encoding="UTF-16"?>
<Task version="1.4" xmlns="http://schemas.microsoft.com/windows/2004/02/mit/task">
  <RegistrationInfo><Description>Crea y conserva las copias automáticas locales de Ranik Store.</Description></RegistrationInfo>
  <Triggers><CalendarTrigger><StartBoundary>${startDate}T03:00:00</StartBoundary><Enabled>true</Enabled><ScheduleByDay><DaysInterval>1</DaysInterval></ScheduleByDay></CalendarTrigger></Triggers>
  <Principals><Principal id="Author"><UserId>${escapeXml(taskUser)}</UserId><LogonType>InteractiveToken</LogonType><RunLevel>LeastPrivilege</RunLevel></Principal></Principals>
  <Settings><MultipleInstancesPolicy>IgnoreNew</MultipleInstancesPolicy><StartWhenAvailable>true</StartWhenAvailable><Enabled>true</Enabled><Hidden>false</Hidden><ExecutionTimeLimit>PT1H</ExecutionTimeLimit></Settings>
  <Actions Context="Author"><Exec><Command>${escapeXml(java)}</Command><Arguments>${escapeXml(argumentsValue)}</Arguments><WorkingDirectory>${escapeXml(workingDirectory)}</WorkingDirectory></Exec></Actions>
</Task>`;
}

export function verifyAutomaticBackupTaskXml(xml, expected) {
  const user = extractXmlValue(xml, 'UserId');
  const logonType = extractXmlValue(xml, 'LogonType');
  const runLevel = extractXmlValue(xml, 'RunLevel') ?? 'LeastPrivilege';
  const startBoundary = extractXmlValue(xml, 'StartBoundary');
  const daysInterval = extractXmlValue(xml, 'DaysInterval');
  const startWhenAvailable = extractXmlValue(xml, 'StartWhenAvailable');
  const enabled = extractXmlValue(xml, 'Enabled') ?? 'true';
  const command = extractXmlValue(xml, 'Command');
  const argumentsValue = extractXmlValue(xml, 'Arguments');
  const workingDirectory = extractXmlValue(xml, 'WorkingDirectory');

  if (!user || logonType !== 'InteractiveToken' || runLevel !== 'LeastPrivilege'
      || !startBoundary?.includes('T03:00:00') || daysInterval !== '1'
      || startWhenAvailable !== 'true' || enabled !== 'true'
      || normalizeExecutable(command ?? '') !== normalizeExecutable(expected.java)
      || !argumentsValue?.includes('--ranik.maintenance-backup')
      || !argumentsValue.includes(expected.databaseUrl)
      || !argumentsValue.includes(expected.backupDirectory)
      || !argumentsValue.includes(expected.diagnosticLog)
      || normalizeExecutable(workingDirectory ?? '') !== normalizeExecutable(expected.workingDirectory)) {
    throw new AutomaticBackupTaskError(
      'El Programador de tareas no confirmó la configuración esperada para la copia automática.',
      xml,
    );
  }
}

function runSchtasks(executable, args, spawnProcess) {
  return new Promise((resolve, reject) => {
    const child = spawnProcess(executable, args, {
      windowsHide: true,
      stdio: ['ignore', 'pipe', 'pipe'],
    });
    let output = '';
    let settled = false;
    const append = (chunk) => { output = (output + chunk).slice(-8000); };
    child.stdout.setEncoding('utf8');
    child.stderr.setEncoding('utf8');
    child.stdout.on('data', append);
    child.stderr.on('data', append);

    function fail(error) {
      if (settled) return;
      settled = true;
      reject(new AutomaticBackupTaskError(
        output.trim() || `No fue posible ejecutar schtasks.exe: ${error.message}`,
        output.trim(),
        error,
      ));
    }

    child.once('error', fail);
    child.once('close', (code) => {
      if (settled) return;
      settled = true;
      if (code === 0) {
        resolve(output);
      } else {
        reject(new AutomaticBackupTaskError(
          output.trim() || `schtasks.exe terminó con código ${code}.`,
          output.trim(),
        ));
      }
    });
  });
}

export function classifyAutomaticBackupTaskError(error) {
  const details = `${error?.message ?? ''}\n${error?.output ?? ''}`;
  return error?.code === 'EACCES' || error?.code === 'EPERM'
      || /access is denied|acceso denegado|0x80070005|\bhr\s*=\s*0x80070005\b/i.test(details)
    ? 'PERMISSION_ERROR'
    : 'CONFIGURATION_ERROR';
}

export async function registerAutomaticBackupTask({
  taskUser,
  java,
  jar,
  databaseUrl,
  mediaDirectory,
  backupDirectory,
  diagnosticLog,
  workingDirectory,
  applicationDataDirectory,
  now = new Date(),
  executable = 'schtasks.exe',
  spawnProcess = spawn,
}) {
  const startDate = [
    now.getFullYear(),
    String(now.getMonth() + 1).padStart(2, '0'),
    String(now.getDate()).padStart(2, '0'),
  ].join('-');
  const expected = {
    java,
    databaseUrl,
    backupDirectory,
    diagnosticLog,
    workingDirectory,
  };
  const xml = createAutomaticBackupTaskXml({
    taskUser,
    java,
    jar,
    databaseUrl,
    mediaDirectory,
    backupDirectory,
    diagnosticLog,
    workingDirectory,
    startDate,
  });
  const xmlPath = path.join(applicationDataDirectory, 'backup-task-registration.xml');
  await mkdir(applicationDataDirectory, { recursive: true });
  await writeFile(xmlPath, `\uFEFF${xml}`, 'utf16le');
  try {
    await runSchtasks(executable, [
      '/Create',
      '/TN',
      automaticBackupTaskName,
      '/XML',
      xmlPath,
      '/F',
    ], spawnProcess);
    const registeredXml = await runSchtasks(executable, [
      '/Query',
      '/TN',
      automaticBackupTaskName,
      '/XML',
    ], spawnProcess);
    verifyAutomaticBackupTaskXml(registeredXml, expected);
    return { taskName: automaticBackupTaskName };
  } finally {
    await unlink(xmlPath).catch((error) => {
      if (error?.code !== 'ENOENT') throw error;
    });
  }
}
