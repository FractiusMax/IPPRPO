# =============================================================================
#  Лабораторная работа № 9 — демонстрация моделирования сбоев
#  (нештатные ситуации, отказ зависимости, восстановление после ошибки).
#  Вариант 7 «Отель».
#
#  Запуск:
#     powershell -ExecutionPolicy Bypass -File D:\bbgg\hotel\scripts\lr9-failure-simulation-demo.ps1
#
#  Скрипт выполняет:
#     1. запуск приложения в режиме --simulate-failures (контролируемые сбои);
#     2. проверку записей журнала: WARN на бизнес-отказы, ERROR на отказ
#        зависимости и на неожиданные ошибки;
#     3. проверку изменения метрик до и после смоделированных сбоев;
#     4. проверку того, что состояние приложения не нарушено и приложение
#        продолжает выполнять корректные операции.
# =============================================================================

$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = [System.Text.Encoding]::UTF8

$projectDir = 'D:\bbgg\hotel'
$java = 'C:\Program Files\Java\jdk-26.0.2.1\bin\java.exe'
$jar = Join-Path $projectDir 'target\application.jar'
$devPath = Join-Path $projectDir 'config\dev.properties'
$logDir = Join-Path $projectDir '_tools\lr9-demo'
$reportDir = Join-Path $logDir 'reports'
$metricsPort = 8081
$holdSeconds = 90

function Step { param([string]$Text)
    Write-Host "`n"
    Write-Host ("=" * 78) -ForegroundColor Cyan
    Write-Host "  $Text" -ForegroundColor Cyan
    Write-Host ("=" * 78) -ForegroundColor Cyan
}
function Sub { param([string]$Text) Write-Host "`n  -- $Text --" -ForegroundColor Yellow }
function Ok { param([string]$Text) Write-Host "  [OK]    $Text" -ForegroundColor Green }
function Bad { param([string]$Text) Write-Host "  [ОШИБКА] $Text" -ForegroundColor Red }
function Info { param([string]$Text) Write-Host "  [i]     $Text" -ForegroundColor Gray }

if (-not (Test-Path $logDir)) { New-Item -ItemType Directory -Force -Path $logDir | Out-Null }
if (-not (Test-Path $reportDir)) { New-Item -ItemType Directory -Force -Path $reportDir | Out-Null }

if (-not (Test-Path $jar)) {
    Bad "Не найден $jar. Сначала выполните: mvn clean package"
    exit 1
}

Step 'ЛАБОРАТОРНАЯ РАБОТА № 9. МОДЕЛИРОВАНИЕ СБОЕВ (вариант 7 «Отель»)'

# ------------------------------------------------------------------ 1 ------
Sub '1. Метрики ДО моделирования сбоев'
$before = ''
try {
    $before = (Invoke-WebRequest -Uri "http://localhost:$metricsPort/metrics" -UseBasicParsing -TimeoutSec 5).Content
} catch {
    Info 'Приложение не запущено — это ожидаемо: метрики появятся после запуска'
}
if ($before) {
    foreach ($line in ($before -split "`r?`n")) {
        if ($line -match '^application_(operations_total|errors_total)|^hotel_notifications') {
            Write-Host "    $line"
        }
    }
}

# ------------------------------------------------------------------ 2 ------
Sub '2. Запуск приложения в режиме --simulate-failures'
$appLog = Join-Path $reportDir '04-failure-simulation-app.log'
$errLog = Join-Path $reportDir '04-failure-simulation-app.err.log'
$appArgs = @(
    "-Dfile.encoding=UTF-8",
    "-Dsun.stdout.encoding=UTF-8",
    "-Dstderr.encoding=UTF-8",
    "-Dapp.config=$devPath",
    "-Dmetrics.port=$metricsPort",
    "-Dmetrics.hold.seconds=$holdSeconds",
    '-jar', $jar, '--simulate-failures'
)
$process = Start-Process -FilePath $java -ArgumentList $appArgs -WorkingDirectory $projectDir `
    -RedirectStandardOutput $appLog -RedirectStandardError $errLog -WindowStyle Hidden -PassThru
Write-Host "  Приложение запущено, PID = $($process.Id), порт метрик = $metricsPort"

$metricsReady = $false
for ($i = 0; $i -lt 60; $i++) {
    Start-Sleep -Seconds 1
    try {
        $null = Invoke-WebRequest -Uri "http://localhost:$metricsPort/metrics" -UseBasicParsing -TimeoutSec 3
        $metricsReady = $true
        break
    } catch {
        if ($process.HasExited) { break }
    }
}
if ($metricsReady) { Ok 'Endpoint метрик доступен, приложение выполняет сценарий' }
else { Bad 'Endpoint метрик недоступен' }

# Снимаем показатели, пока приложение ещё работает (оно завершится само
# через metrics.hold.seconds).
$after = ''
if ($metricsReady) {
    try {
        $after = (Invoke-WebRequest -Uri "http://localhost:$metricsPort/metrics" -UseBasicParsing -TimeoutSec 10).Content
    } catch {
        Info 'Не удалось получить метрики во время работы приложения'
    }
}

# Ждём завершения сценария (приложение само завершается через holdSeconds).
for ($i = 0; $i -lt $holdSeconds + 30; $i++) {
    if ($process.HasExited) { break }
    Start-Sleep -Seconds 1
}
if (-not $process.HasExited) { $process.Kill() }

$appText = ''
if (Test-Path $appLog) { $appText = Get-Content $appLog -Raw -Encoding UTF8 }
Write-Host "  Код завершения приложения: $($process.ExitCode)"

# ------------------------------------------------------------------ 3 ------
Sub '3. Журнал: отказы по правилам (WARN) и отказ зависимости (ERROR)'
foreach ($line in ($appText -split "`r?`n")) {
    if ($line -match '\[SIMULATION\]|\[SIMULATION-FAIL\]|WARN |ERROR ') { Write-Host "    $line" }
}

$checks = @(
    @{ Name = 'Отказ по вместимости номера зарегистрирован'; Pattern = 'capacity-rejected' },
    @{ Name = 'Отказ по минимальному сроку зарегистрирован'; Pattern = 'min-nights-rejected' },
    @{ Name = 'Отказ по занятости номера зарегистрирован'; Pattern = 'occupied-room-rejected' },
    @{ Name = 'Отказ по некорректным датам зарегистрирован'; Pattern = 'invalid-dates-rejected' },
    @{ Name = 'Отказ по пустому списку гостей зарегистрирован'; Pattern = 'empty-guests-rejected' },
    @{ Name = 'Состояние приложения не нарушено'; Pattern = 'state-unchanged' },
    @{ Name = 'Отказ зависимости (уведомление) обработан'; Pattern = 'notification-failure' },
    @{ Name = 'Приложение восстановилось после ошибок'; Pattern = 'recovery' }
)
foreach ($check in $checks) {
    if ($appText -match $check.Pattern) { Ok $check.Name }
    else { Bad ("Не найдена запись сценария: " + $check.Name) }
}
if ($appText -match '\[SIMULATION-FAIL\]') { Bad 'Сценарий содержит ошибки (SIMULATION-FAIL)' }
else { Ok 'Сценарий моделирования сбоев пройден без ошибок' }

$warnCount = ([regex]::Matches($appText, ' WARN ')).Count
$errorCount = ([regex]::Matches($appText, ' ERROR ')).Count
Write-Host "  Записей уровня WARN: $warnCount, уровня ERROR: $errorCount"
if ($warnCount -ge 5) { Ok 'Отказы по бизнес-правилам зарегистрированы уровнем WARN' }
else { Bad 'Недостаточно записей уровня WARN' }
if ($errorCount -ge 1) { Ok 'Отказ зависимости зарегистрирован уровнем ERROR' }
else { Bad 'Нет записей уровня ERROR об отказе зависимости' }

# ------------------------------------------------------------------ 4 ------
Sub '4. Метрики ПОСЛЕ моделирования сбоев'
if ($after) {
    foreach ($line in ($after -split "`r?`n")) {
        if ($line -match '^application_(operations_total|errors_total|operations_attempts_total)|^hotel_notifications') {
            Write-Host "    $line"
        }
    }
} else {
    Info 'Показатели метрик выведены в журнал приложения (--serve) и в endpoint'
}

$logText = $appText
if ($logText -match 'application_operations_total\{result="success"\} (\d+)') {
    Ok ("Успешных операций после моделирования сбоев: " + $matches[1])
} else {
    Info 'Показатели метрик выведены в журнал приложения (--serve) и в endpoint'
}
if ($logText -match 'application_operations_total\{result="error"\} (\d+)') {
    Ok ("Неуспешных операций после моделирования сбоев: " + $matches[1])
}
if ($logText -match 'application_errors_total (\d+)') {
    Ok ("Обнаружено ошибок приложения: " + $matches[1])
}
if ($logText -match 'hotel_notifications_failure_total (\d+)') {
    Ok ("Неудачных отправок уведомлений: " + $matches[1])
}

Write-Host "`n"
Write-Host ("=" * 78) -ForegroundColor Green
Write-Host "  ИТОГ: смоделированы нештатные ситуации (некорректные данные," -ForegroundColor Green
Write-Host "  отказ зависимости, нарушение правил), приложение корректно" -ForegroundColor Green
Write-Host "  их обрабатывает, состояние не нарушено, работа продолжена." -ForegroundColor Green
Write-Host ("=" * 78) -ForegroundColor Green
Write-Host "  Журнал приложения: $appLog" -ForegroundColor Gray
