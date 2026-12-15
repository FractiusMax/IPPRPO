# =============================================================================
#  Лабораторная работа № 9 — демонстрация негативного тестирования,
#  граничных значений и сохранения состояния приложения.
#  Вариант 7 «Отель».
#
#  Запуск:
#     powershell -ExecutionPolicy Bypass -File D:\bbgg\hotel\scripts\lr9-reliability-demo.ps1
#
#  Скрипт выполняет:
#     1. запуск дополнительных тестов надёжности (этап Reliability Testing);
#     2. проверку количества выполненных тестов и отсутствия пропусков;
#     3. демонстрацию граничных значений количества гостей и срока проживания;
#     4. проверку того, что неудачная операция не меняет состояние приложения.
# =============================================================================

$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = [System.Text.Encoding]::UTF8

$projectDir = 'D:\bbgg\hotel'
$logDir = Join-Path $projectDir '_tools\lr9-demo'
$reportDir = Join-Path $projectDir '_tools\lr9-demo\reports'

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

Step 'ЛАБОРАТОРНАЯ РАБОТА № 9. ПРОВЕРКА НАДЁЖНОСТИ (вариант 7 «Отель»)'

# ------------------------------------------------------------------ 1 ------
Sub '1. Этап Reliability Testing: дополнительные тесты надёжности'
$testLog = Join-Path $reportDir '01-reliability-tests.log'
$env:JAVA_TOOL_OPTIONS = '-Dfile.encoding=UTF-8 -Dsun.stdout.encoding=UTF-8 -Dstderr.encoding=UTF-8'
Push-Location $projectDir
& cmd.exe /c "mvn -B test -Dtest=hotel.reliability.BookingReliabilityTest,hotel.reliability.FailureSimulationTest -Dsurefire.failIfNoSpecifiedTests=true > `"$testLog.raw`" 2>&1"
$exitCode = $LASTEXITCODE
Pop-Location
if (Test-Path "$testLog.raw") {
    $body = [System.IO.File]::ReadAllText("$testLog.raw", [System.Text.Encoding]::UTF8)
    [System.IO.File]::WriteAllText($testLog, $body, (New-Object System.Text.UTF8Encoding($false)))
    Remove-Item -LiteralPath "$testLog.raw" -Force
}

$testText = ''
if (Test-Path $testLog) { $testText = Get-Content $testLog -Raw -Encoding UTF8 }
foreach ($line in ($testText -split "`r?`n")) {
    if ($line -match 'Tests run:|BUILD ') { Write-Host "    $line" }
}
if ($exitCode -eq 0) {
    Ok "Этап Reliability Testing завершился успешно (код $exitCode)"
} else {
    Bad "Этап Reliability Testing завершился с ошибкой (код $exitCode)"
}

$newTests = ([regex]::Matches($testText, 'Tests run: \d+, Failures: 0, Errors: 0, Skipped: 0, Time elapsed')).Count
Write-Host "  Выполнено тестовых наборов: $newTests"
if ($newTests -ge 2) { Ok 'Оба класса тестов надёжности выполнены (негативные и моделирование сбоев)' }
else { Bad 'Ожидались два класса тестов надёжности' }

# ------------------------------------------------------------------ 2 ------
Sub '2. Граничные значения основного параметра (количество гостей и срок проживания)'
$boundaryLog = Join-Path $reportDir '02-boundary-values.log'
$appLog = Join-Path $logDir 'boundary-app.log'
$java = 'C:\Program Files\Java\jdk-26.0.2.1\bin\java.exe'
$jar = Join-Path $projectDir 'target\application.jar'

if (Test-Path $jar) {
    $devPath = Join-Path $projectDir 'config\dev.properties'
    # JAVA_TOOL_OPTIONS убираем: иначе JVM пишет служебное сообщение
    # "Picked up JAVA_TOOL_OPTIONS" в stderr, а PowerShell 5.1 считает
    # вывод native-команды в stderr ошибкой при ErrorActionPreference=Stop.
    $savedToolOptions = $env:JAVA_TOOL_OPTIONS
    $env:JAVA_TOOL_OPTIONS = ''
    $ErrorActionPreference = 'Continue'
    & $java "-Dfile.encoding=UTF-8" "-Dstdout.encoding=UTF-8" "-Dstderr.encoding=UTF-8" `
        "-Dapp.config=$devPath" -jar $jar > $appLog 2>&1
    $appCode = $LASTEXITCODE
    $ErrorActionPreference = 'Stop'
    $env:JAVA_TOOL_OPTIONS = $savedToolOptions
    $appText = Get-Content $appLog -Raw -Encoding UTF8
    Write-Host "  Демонстрационный сценарий, код завершения = $appCode"
    foreach ($line in ($appText -split "`r?`n")) {
        if ($line -match '\[SCENARIO\]|\[RESULT\]') { Write-Host "    $line" }
    }
    if ($appText -match '\[SCENARIO\] booking-created:.*суток: 2') {
        Ok 'Граничное значение срока проживания (минимум окружения) принято'
    } else {
        Bad 'Граничное значение срока проживания не принято'
    }
    if ($appText -match '\[SCENARIO\] capacity-rejected') {
        Ok 'Превышение вместимости номера отклонено'
    } else {
        Bad 'Превышение вместимости номера не отклонено'
    }
    if ($appText -match '\[SCENARIO\] min-nights-rejected') {
        Ok 'Нарушение минимальной продолжительности проживания отклонено'
    } else {
        Bad 'Нарушение минимальной продолжительности проживания не отклонено'
    }
} else {
    Info "JAR-файл не найден ($jar) — демонстрация граничных значений пропущена"
    Info 'Соберите проект: mvn clean package'
}

# ------------------------------------------------------------------ 3 ------
Sub '3. Сохранение состояния приложения после неудачной операции'
$stateLog = Join-Path $reportDir '03-state-check.log'
Push-Location $projectDir
& cmd.exe /c "mvn -B test -Dtest=hotel.reliability.BookingReliabilityTest#rejectedOperationsDoNotChangeState+applicationContinuesToWorkAfterRejectedOperations+rejectedOperationDoesNotCancelExistingBooking > `"$stateLog.raw`" 2>&1"
$stateCode = $LASTEXITCODE
Pop-Location
if (Test-Path "$stateLog.raw") {
    $body = [System.IO.File]::ReadAllText("$stateLog.raw", [System.Text.Encoding]::UTF8)
    [System.IO.File]::WriteAllText($stateLog, $body, (New-Object System.Text.UTF8Encoding($false)))
    Remove-Item -LiteralPath "$stateLog.raw" -Force
}
$stateText = ''
if (Test-Path $stateLog) { $stateText = Get-Content $stateLog -Raw -Encoding UTF8 }
foreach ($line in ($stateText -split "`r?`n")) {
    if ($line -match 'Tests run:.*BookingReliabilityTest') { Write-Host "    $line" }
}
if ($stateCode -eq 0) {
    Ok 'Неудачные операции не изменили состояние приложения, работа продолжена'
} else {
    Bad 'Проверка сохранения состояния не пройдена'
}

Write-Host "`n"
Write-Host ("=" * 78) -ForegroundColor Green
Write-Host "  ИТОГ: негативные тесты, граничные значения и сохранение" -ForegroundColor Green
Write-Host "  состояния проверены автоматическими тестами надёжности." -ForegroundColor Green
Write-Host ("=" * 78) -ForegroundColor Green
Write-Host "  Журналы: $reportDir" -ForegroundColor Gray
