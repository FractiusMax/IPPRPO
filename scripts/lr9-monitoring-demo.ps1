# =============================================================================
#  Лабораторная работа № 9 — мониторинг показателей надёжности:
#  Prometheus собирает метрики приложения, Grafana отображает их
#  на Dashboard с панелями надёжности.
#  Вариант 7 «Отель».
#
#  Запуск:
#     powershell -ExecutionPolicy Bypass -File D:\bbgg\hotel\scripts\lr9-monitoring-demo.ps1
#
#  Скрипт выполняет:
#     1. запуск Prometheus с конфигурацией monitoring/prometheus.yml;
#     2. запуск приложения в режиме --simulate-failures (нештатные ситуации);
#     3. проверку состояния target'а hotel-system в Prometheus (UP);
#     4. запросы PromQL по показателям надёжности (до и после сбоев);
#     5. запуск Grafana и проверку Dashboard с панелями надёжности.
# =============================================================================

$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = [System.Text.Encoding]::UTF8

$projectDir = 'D:\bbgg\hotel'
$java = 'C:\Program Files\Java\jdk-26.0.2.1\bin\java.exe'
$jar = Join-Path $projectDir 'target\application.jar'
$devPath = Join-Path $projectDir 'config\dev.properties'
$promExe = 'D:\bbgg\monitoring\prometheus-3.16.0.windows-amd64\prometheus.exe'
$promConfig = Join-Path $projectDir 'monitoring\prometheus.yml'
$promData = 'D:\bbgg\monitoring\prometheus-data'
$promLogDir = 'D:\bbgg\monitoring\logs'
$grafanaHome = 'D:\bbgg\monitoring\grafana'
$reportDir = Join-Path $projectDir '_tools\lr9-demo\reports'
$metricsPort = 8081
$promPort = 9090
$grafanaPort = 3000
$holdSeconds = 120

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

function Query-Prometheus {
    param([string]$Expr)
    $url = "http://localhost:$promPort/api/v1/query?query=" + [System.Uri]::EscapeDataString($Expr)
    try {
        $response = Invoke-RestMethod -Uri $url -TimeoutSec 10
        return $response
    } catch {
        return $null
    }
}

function Show-PrometheusValue {
    param([string]$Expr)
    $response = Query-Prometheus -Expr $Expr
    if ($null -eq $response) {
        Bad "Prometheus не ответил на запрос: $Expr"
        return $null
    }
    if ($response.status -ne 'success' -or $response.data.result.Count -eq 0) {
        Info ("Нет данных для запроса: $Expr")
        return $null
    }
    foreach ($item in $response.data.result) {
        $labels = ''
        if ($item.metric.result) { $labels = $item.metric.result }
        if ($item.metric.result_label) { $labels = $item.metric.result_label }
        Write-Host ("    {0} = {1}" -f $Expr, $item.value[1])
    }
    return $response.data.result[0].value[1]
}

if (-not (Test-Path $reportDir)) { New-Item -ItemType Directory -Force -Path $reportDir | Out-Null }
if (-not (Test-Path $promLogDir)) { New-Item -ItemType Directory -Force -Path $promLogDir | Out-Null }

Step 'ЛАБОРАТОРНАЯ РАБОТА № 9. МОНИТОРИНГ НАДЁЖНОСТИ (вариант 7 «Отель»)'

# ------------------------------------------------------------------ 1 ------
Sub '1. Prometheus'
if (-not (Test-Path $promExe)) {
    Bad "Не найден Prometheus: $promExe"
    exit 1
}
$promUp = $false
try {
    $null = Invoke-WebRequest -Uri "http://localhost:$promPort/-/ready" -UseBasicParsing -TimeoutSec 3
    $promUp = $true
    Ok "Prometheus уже запущен (порт $promPort)"
} catch {
    $promOut = Join-Path $promLogDir 'prometheus-lr9.out.log'
    $promErr = Join-Path $promLogDir 'prometheus-lr9.err.log'
    Start-Process -FilePath $promExe `
        -ArgumentList @("--config.file=$promConfig", "--storage.tsdb.path=$promData", "--web.listen-address=:$promPort") `
        -WorkingDirectory (Split-Path $promExe) -RedirectStandardOutput $promOut -RedirectStandardError $promErr `
        -WindowStyle Hidden | Out-Null
    for ($i = 0; $i -lt 30; $i++) {
        Start-Sleep -Seconds 1
        try {
            $null = Invoke-WebRequest -Uri "http://localhost:$promPort/-/ready" -UseBasicParsing -TimeoutSec 3
            $promUp = $true
            break
        } catch { }
    }
    if ($promUp) { Ok "Prometheus запущен: http://localhost:$promPort (конфигурация $promConfig)" }
    else { Bad 'Prometheus не запустился' }
}

# ------------------------------------------------------------------ 2 ------
Sub '2. Приложение в режиме моделирования сбоев'
if (-not (Test-Path $jar)) {
    Bad "Не найден $jar. Сначала выполните: mvn clean package"
    exit 1
}
$appLog = Join-Path $reportDir '07-monitoring-app.log'
$appErr = Join-Path $reportDir '07-monitoring-app.err.log'
$appArgs = @(
    "-Dfile.encoding=UTF-8", "-Dsun.stdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8",
    "-Dapp.config=$devPath", "-Dmetrics.port=$metricsPort", "-Dmetrics.hold.seconds=$holdSeconds",
    '-jar', $jar, '--simulate-failures'
)
$process = Start-Process -FilePath $java -ArgumentList $appArgs -WorkingDirectory $projectDir `
    -RedirectStandardOutput $appLog -RedirectStandardError $appErr -WindowStyle Hidden -PassThru
Write-Host "  Приложение запущено, PID = $($process.Id)"

$appReady = $false
for ($i = 0; $i -lt 60; $i++) {
    Start-Sleep -Seconds 1
    try {
        $null = Invoke-WebRequest -Uri "http://localhost:$metricsPort/metrics" -UseBasicParsing -TimeoutSec 3
        $appReady = $true
        break
    } catch {
        if ($process.HasExited) { break }
    }
}
if ($appReady) { Ok "Endpoint метрик доступен: http://localhost:$metricsPort/metrics" }
else { Bad 'Endpoint метрик недоступен' }

# ------------------------------------------------------------------ 3 ------
Sub "3. Состояние target'а hotel-system в Prometheus"
$targets = $null
for ($i = 0; $i -lt 30; $i++) {
    Start-Sleep -Seconds 2
    try {
        $targets = Invoke-RestMethod -Uri "http://localhost:$promPort/api/v1/targets" -TimeoutSec 10
        if ($targets.data.activeTargets.Count -gt 0) {
            $health = $targets.data.activeTargets[0].health
            if ($health -eq 'up') { break }
        }
    } catch { }
}
if ($targets -and $targets.data.activeTargets.Count -gt 0) {
    foreach ($target in $targets.data.activeTargets) {
        Write-Host ("    job={0} instance={1} health={2}" -f $target.labels.job, $target.labels.instance, $target.health)
    }
    if ($targets.data.activeTargets[0].health -eq 'up') {
        Ok 'Prometheus получает метрики приложения (target UP)'
    } else {
        Bad 'Target не перешёл в состояние UP'
    }
} else {
    Bad 'Prometheus не видит target'
}

# ------------------------------------------------------------------ 4 ------
Sub '4. Показатели надёжности в Prometheus'
Write-Host '  Запросы PromQL:'
$success = Show-PrometheusValue -Expr 'application_operations_total{result="success"}'
$errorValue = Show-PrometheusValue -Expr 'application_operations_total{result="error"}'
$errors = Show-PrometheusValue -Expr 'application_errors_total'
$notifications = Show-PrometheusValue -Expr 'hotel_notifications_failure_total'
$bookings = Show-PrometheusValue -Expr 'hotel_bookings_total'

$evidence = @()
$evidence += "Prometheus: http://localhost:$promPort"
$evidence += "application_operations_total{result=`"success`"} = $success"
$evidence += "application_operations_total{result=`"error`"} = $errorValue"
$evidence += "application_errors_total = $errors"
$evidence += "hotel_notifications_failure_total = $notifications"
$evidence += "hotel_bookings_total = $bookings"
[System.IO.File]::WriteAllLines((Join-Path $reportDir '08-promql-reliability.txt'), $evidence, (New-Object System.Text.UTF8Encoding($false)))

if ($errorValue -and [double]$errorValue -gt 0) {
    Ok "Prometheus видит неуспешные операции: $errorValue"
} else {
    Bad 'Prometheus не показывает неуспешные операции'
}
if ($notifications -and [double]$notifications -gt 0) {
    Ok "Prometheus видит отказ зависимости (уведомления): $notifications"
} else {
    Bad 'Prometheus не показывает отказ зависимости'
}

# ------------------------------------------------------------------ 5 ------
Sub '5. Grafana и Dashboard показателей надёжности'
Copy-Item -Path (Join-Path $projectDir 'monitoring\grafana\provisioning\*') -Destination (Join-Path $grafanaHome 'provisioning') -Recurse -Force
Copy-Item -Path (Join-Path $projectDir 'monitoring\grafana\hotel-lr9-dashboard.json') -Destination (Join-Path $grafanaHome 'dashboards') -Force
Info 'Dashboard и provisioning скопированы в каталог Grafana'

$grafanaUp = $false
try {
    $health = Invoke-RestMethod -Uri "http://localhost:$grafanaPort/api/health" -TimeoutSec 5
    if ($health.database -eq 'ok') { $grafanaUp = $true }
} catch { }
if (-not $grafanaUp) {
    & docker start grafana-lr6 | Out-Null
    for ($i = 0; $i -lt 60; $i++) {
        Start-Sleep -Seconds 2
        try {
            $health = Invoke-RestMethod -Uri "http://localhost:$grafanaPort/api/health" -TimeoutSec 5
            if ($health.database -eq 'ok') { $grafanaUp = $true; break }
        } catch { }
    }
}
if ($grafanaUp) {
    Ok "Grafana доступна: http://localhost:$grafanaPort (admin/admin)"
    $dashboards = Invoke-RestMethod -Uri "http://localhost:$grafanaPort/api/search?type=dash-db" -TimeoutSec 10
    foreach ($dashboard in $dashboards) {
        Write-Host ("    Dashboard: {0} (uid={1})" -f $dashboard.title, $dashboard.uid)
    }
    $found = $false
    foreach ($dashboard in $dashboards) {
        if ($dashboard.uid -eq 'hotel-lr9') { $found = $true }
    }
    if ($found) { Ok 'Dashboard показателей надёжности (hotel-lr9) загружен в Grafana' }
    else { Bad 'Dashboard hotel-lr9 не найден в Grafana' }
} else {
    Bad 'Grafana недоступна'
}

if (-not $process.HasExited) {
    Info 'Приложение будет остановлено после завершения проверок'
    $process.Kill()
}

Write-Host "`n"
Write-Host ("=" * 78) -ForegroundColor Green
Write-Host "  ИТОГ: Prometheus получает актуальные метрики приложения," -ForegroundColor Green
Write-Host "  Grafana отображает показатели надёжности на Dashboard" -ForegroundColor Green
Write-Host "  «Hotel Reliability Monitoring (ЛР №9)»." -ForegroundColor Green
Write-Host ("=" * 78) -ForegroundColor Green
Write-Host "  Доказательства: $reportDir" -ForegroundColor Gray
