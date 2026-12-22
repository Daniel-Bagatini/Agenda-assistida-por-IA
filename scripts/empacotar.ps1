<#
.SYNOPSIS
  Gera o aplicativo Windows da Agenda IA com o Java embutido (jpackage).

.DESCRIPTION
  -Tipo app-image (padrão): cria dist\AgendaIA\AgendaIA.exe, pronto para usar (pode copiar a pasta).
  -Tipo exe ou msi: cria um instalador. Requer o WiX Toolset instalado (https://wixtoolset.org).

.EXAMPLE
  .\scripts\empacotar.ps1
  .\scripts\empacotar.ps1 -Tipo exe
#>
param(
    [ValidateSet('app-image', 'exe', 'msi')]
    [string]$Tipo = 'app-image',
    [switch]$PularTestes
)

# 'Continue': no Windows PowerShell 5.1, avisos que Java/Maven escrevem no stderr virariam erros fatais.
# Cada etapa confere $LASTEXITCODE e interrompe o script se falhar.
$ErrorActionPreference = 'Continue'
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

# JDK em uso (o jpackage vem junto com o JDK 14+)
$javaHome = if ($env:JAVA_HOME) { $env:JAVA_HOME } else {
    (cmd /c 'java -XshowSettings:properties -version 2>&1' | Select-String 'java.home' | Select-Object -First 1).ToString().Split('=')[1].Trim()
}
$jpackage = Join-Path $javaHome 'bin\jpackage.exe'
if (-not (Test-Path $jpackage)) { throw "jpackage não encontrado em $javaHome. Instale um JDK 21 ou mais novo." }

Write-Host '==> Compilando com Maven...'
$mvnArgs = @('-B', '-q', 'clean', 'install')
if ($PularTestes) { $mvnArgs += '-DskipTests' }
& .\mvnw.cmd @mvnArgs
if ($LASTEXITCODE -ne 0) { throw 'Falha na compilação.' }

$target = Join-Path $root 'desktop\target'
$inputDir = Join-Path $target 'jpackage-input'
if (Test-Path $inputDir) { Remove-Item -Recurse -Force $inputDir -ErrorAction Stop }
New-Item -ItemType Directory $inputDir | Out-Null
Copy-Item (Join-Path $target 'agenda-ia.jar') $inputDir
Copy-Item (Join-Path $target 'lib\*.jar') $inputDir

Write-Host '==> Gerando ícone...'
$icon = Join-Path $target 'icon.ico'
& (Join-Path $javaHome 'bin\java.exe') -cp "$inputDir\*" br.com.agendaia.desktop.system.AppIcon $icon
if ($LASTEXITCODE -ne 0) { throw 'Falha ao gerar o ícone.' }

$dist = Join-Path $root 'dist'
$appDir = Join-Path $dist 'AgendaIA'
if (Test-Path $appDir) { Remove-Item -Recurse -Force $appDir -ErrorAction Stop }

# módulos do Java que o app usa (runtime enxuto em vez do JDK inteiro)
$modules = 'java.base,java.desktop,java.sql,java.net.http,java.logging,java.naming,java.management,' +
           'java.scripting,java.xml,jdk.unsupported,jdk.crypto.ec,jdk.crypto.mscapi,jdk.localedata,' +
           'jdk.charsets,jdk.zipfs'

$jpArgs = @(
    '--type', $Tipo,
    '--name', 'AgendaIA',
    '--app-version', '0.1.0',
    '--vendor', 'Agenda IA',
    '--description', 'Agenda com assistente de IA',
    '--input', $inputDir,
    '--main-jar', 'agenda-ia.jar',
    '--main-class', 'br.com.agendaia.desktop.Launcher',
    '--icon', $icon,
    '--dest', $dist,
    '--add-modules', $modules,
    '--jlink-options', '--strip-debug --no-man-pages --no-header-files',
    '--java-options', '-Dfile.encoding=UTF-8'
)
if ($Tipo -ne 'app-image') {
    $jpArgs += @('--win-per-user-install', '--win-menu', '--win-shortcut', '--win-dir-chooser',
                 '--win-upgrade-uuid', '6f3b1d0e-5a8e-4c41-9b7c-2f1e8a4d3c21')
}

Write-Host "==> Empacotando ($Tipo)..."
& $jpackage @jpArgs
if ($LASTEXITCODE -ne 0) { throw 'Falha no jpackage.' }

if ($Tipo -eq 'app-image') {
    Write-Host "Pronto: $appDir\AgendaIA.exe"
} else {
    Write-Host "Pronto: instalador em $dist"
}
