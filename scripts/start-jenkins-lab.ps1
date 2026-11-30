# start-jenkins-lab.ps1 - запуск отдельного экземпляра Jenkins для показа лабораторных работ № 7 и № 8.
#
# Экземпляр нужен только для защиты: в нём уже есть Job `Lab8-Hotel`
# (12 сборок с журналами), Job `Lab8-Hotel-Rollback` (4 сборки) и
# Credential `hotel-admin-token`. Основной Jenkins пользователя (служба
# `jenkins`, порт 8080) этот скрипт не затрагивает.
#
# Запуск:
#   powershell -ExecutionPolicy Bypass -File D:\bbgg\hotel\scripts\start-jenkins-lab.ps1
#
# Остановка:
#   powershell -ExecutionPolicy Bypass -File D:\bbgg\hotel\scripts\start-jenkins-lab.ps1 -Stop
#
# После запуска Jenkins доступен по адресу http://127.0.0.1:8090
param(
    [switch]$Stop
)

$ErrorActionPreference = 'Stop'

$JenkinsHome = 'D:\bbgg\jenkins-verify\jenkins_home'
$JenkinsWar = 'D:\10K\Jenkins.war'
$JavaExe = 'C:\Program Files\Java\jdk-25.0.4.1\bin\java.exe'
$Port = 8090
$Url = "http://127.0.0.1:$Port"

function Get-JenkinsProcess {
    Get-CimInstance Win32_Process -Filter "Name='java.exe'" |
        Where-Object { $_.CommandLine -match 'Jenkins\.war' -and $_.CommandLine -match "--httpPort=$Port" }
}

# --- Остановка ---
if ($Stop) {
    $processes = Get-JenkinsProcess
    if (-not $processes) {
        Write-Host "Jenkins на порту $Port не запущен."
        exit 0
    }
    foreach ($process in $processes) {
        Stop-Process -Id $process.ProcessId
        Write-Host "Остановлен процесс Jenkins (PID $($process.ProcessId))."
    }
    exit 0
}

# --- Запуск ---
if (Get-JenkinsProcess) {
    Write-Host "Jenkins уже запущен: $Url"
    Write-Host "Откройте в браузере: $Url/job/Lab8-Hotel/"
    exit 0
}

if (-not (Test-Path $JenkinsHome)) {
    throw "Каталог JENKINS_HOME не найден: $JenkinsHome"
}
if (-not (Test-Path $JenkinsWar)) {
    throw "Файл Jenkins.war не найден: $JenkinsWar"
}
if (-not (Test-Path $JavaExe)) {
    throw "Java не найдена: $JavaExe"
}

$env:JENKINS_HOME = $JenkinsHome
$log = 'D:\bbgg\hotel\_tools\jenkins-lab.out.log'
$err = 'D:\bbgg\hotel\_tools\jenkins-lab.err.log'

Start-Process $JavaExe -ArgumentList `
    '-Djenkins.install.runSetupWizard=false', `
    '-jar', $JenkinsWar, `
    "--httpPort=$Port", `
    '--httpListenAddress=127.0.0.1' `
    -RedirectStandardOutput $log -RedirectStandardError $err -WindowStyle Hidden

Write-Host 'Запускаю Jenkins, жду готовности...'
$ready = $false
$started = Get-Date
for ($i = 1; $i -le 60; $i++) {
    Start-Sleep -Seconds 2
    if (-not (Get-JenkinsProcess)) {
        throw "Процесс Jenkins завершился, не успев подняться. Журнал: $err"
    }
    try {
        # -UseBasicParsing обязателен на PowerShell 5.1: без него
        # Invoke-WebRequest пытается инициализировать Internet Explorer
        # и на этой машине виснет на десятки секунд.
        $response = Invoke-WebRequest -Uri "$Url/api/json" -UseBasicParsing -TimeoutSec 3
        if ($response.StatusCode -eq 200) {
            $ready = $true
            break
        }
    } catch {
        # Jenkins ещё поднимается - ждём следующую попытку
    }
}

if (-not $ready) {
    $seconds = [int]((Get-Date) - $started).TotalSeconds
    Write-Host "Jenkins не ответил за $seconds секунд. Журнал запуска: $err"
    exit 1
}

Write-Host ''
Write-Host "Jenkins готов:            $Url"
Write-Host "Job Lab8-Hotel:           $Url/job/Lab8-Hotel/"
Write-Host "Job Lab8-Hotel-Rollback:  $Url/job/Lab8-Hotel-Rollback/"
Write-Host "Credential:               hotel-admin-token (уже создан)"
Write-Host ''
Write-Host 'Остановить: powershell -ExecutionPolicy Bypass -File D:\bbgg\hotel\scripts\start-jenkins-lab.ps1 -Stop'
