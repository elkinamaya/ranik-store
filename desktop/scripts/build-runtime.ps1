param(
    [string]$Architecture = "x64"
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$runtimeDirectory = Join-Path (Join-Path $root "desktop") "runtime"

if ($Architecture -ne "x64") {
    throw "La distribución actual solo admite arquitectura Windows x64."
}

$javaHome = $env:JAVA_HOME
if (-not $javaHome) {
    $javaExecutable = Get-Command java.exe -ErrorAction Stop
    $javaPath = $javaExecutable.Source
    $javaHome = Split-Path -Parent (Split-Path -Parent $javaPath)
}
$jlink = Join-Path $javaHome "bin\jlink.exe"
if (-not (Test-Path -LiteralPath $jlink)) {
    throw "No se encontró jlink.exe en el JDK seleccionado. Instala un JDK completo de Java 21."
}

if (Test-Path -LiteralPath $runtimeDirectory) {
    Remove-Item -LiteralPath $runtimeDirectory -Recurse -Force
}

$modules = @(
    "java.base",
    "java.compiler",
    "java.desktop",
    "java.instrument",
    "java.logging",
    "java.management",
    "java.naming",
    "java.net.http",
    "java.rmi",
    "java.scripting",
    "java.security.jgss",
    "java.sql",
    "java.xml",
    "jdk.crypto.cryptoki",
    "jdk.crypto.ec",
    "jdk.httpserver",
    "jdk.unsupported",
    "jdk.zipfs"
)

& $jlink --module-path "$javaHome\jmods" --add-modules ($modules -join ",") --strip-debug --compress zip-6 --no-header-files --no-man-pages --output $runtimeDirectory
if ($LASTEXITCODE -ne 0) {
    throw "jlink terminó con código $LASTEXITCODE."
}

Write-Output "JAVA_RUNTIME_READY=$runtimeDirectory"
