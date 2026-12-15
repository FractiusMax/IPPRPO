# =============================================================================
#  Лабораторная работа № 9 — демонстрация моделирования ошибки конфигурации.
#  Вариант 7 «Отель».
#
#  Запуск:
#     powershell -ExecutionPolicy Bypass -File D:\bbgg\hotel\scripts\lr9-config-error-demo.ps1
#
#  Скрипт выполняет:
#     1. подготовку временных копий конфигурации с ошибками
#        (отсутствующий параметр, неверный тип, недопустимое значение);
#     2. запуск приложения с каждой копией;
#     3. проверку сообщения об ошибке в журнале и ненулевого кода завершения;
#     4. проверку того, что рабочие конфигурации не изменены.
# =============================================================================

$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = [System.Text.Encoding]::UTF8

$projectDir = 'D:\bbgg\hotel'
$java = 'C:\Program Files\Java\jdk-26.0.2.1\bin\java.exe'
$jar = Join-Path $projectDir 'target\application.jar'
$devPath = Join-Path $projectDir 'config\dev.properties'
$testPath = Join-Path $projectDir 'config\test.properties'
$logDir = Join-Path $projectDir '_tools\lr9-demo'
$reportDir = Join-Path $logDir 'reports'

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

Step 'ЛАБОРАТОРНАЯ РАБОТА № 9. ОШИБКА КОНФИГУРАЦИИ (вариант 7 «Отель»)'

$devHashBefore = (Get-FileHash $devPath -Algorithm SHA256).Hash
$testHashBefore = (Get-FileHash $testPath -Algorithm SHA256).Hash
$base = Get-Content $devPath -Encoding UTF8 -Raw

function Test-BrokenConfig {
    param([string]$Name, [string]$Content, [string]$Expected)

    $path = Join-Path $logDir ($Name + '.properties')
    [System.IO.File]::WriteAllText($path, $Content, (New-Object System.Text.UTF8Encoding($false)))
    $log = Join-Path $reportDir ("05-config-error-$Name.log")

    # Вывод native-команды в stderr не должен прерывать сценарий:
    # PowerShell 5.1 считает его ошибкой при ErrorActionPreference=Stop.
    $ErrorActionPreference = 'Continue'
    & $java "-Dfile.encoding=UTF-8" "-Dsun.stdout.encoding=UTF-8" "-Dstderr.encoding=UTF-8" `
        "-Dapp.config=$path" -jar $jar > $log 2>&1
    $code = $LASTEXITCODE
    $ErrorActionPreference = 'Stop'
    $text = Get-Content $log -Raw -Encoding UTF8

    Write-Host "  [$Name] код завершения = $code"
    foreach ($line in ($text -split "`r?`n")) {
        if ($line -match 'CONFIG-ERROR') { Write-Host "    $line" }
    }
    if ($code -eq 2 -and $text -match [regex]::Escape($Expected)) {
        Ok "[$Name] ошибка обнаружена, приложение не запустилось с некорректной конфигурацией"
    } else {
        Bad "[$Name] ожидалась ошибка конфигурации: $Expected"
    }
    if ($text -match '\[RESULT\] OK') {
        Bad "[$Name] приложение продолжило работу с некорректной конфигурацией"
    } else {
        Ok "[$Name] приложение не продолжило работу с некорректной конфигурацией"
    }
}

Sub '1. Отсутствующий обязательный параметр room.max.guests'
Test-BrokenConfig -Name 'missing-parameter' -Expected 'room.max.guests' `
    -Content ($base -replace '(?m)^room\.max\.guests=.*\r?\n', '')

Sub '2. Недопустимое значение параметра booking.min.nights'
Test-BrokenConfig -Name 'wrong-value' -Expected 'не меньше 1' `
    -Content ($base -replace 'booking\.min\.nights=2', 'booking.min.nights=0')

Sub '3. Нечисловое значение параметра room.max.guests'
Test-BrokenConfig -Name 'wrong-type' -Expected 'целым числом' `
    -Content ($base -replace 'room\.max\.guests=2', 'room.max.guests=abc')

Sub '4. Контрольная проверка: рабочая конфигурация не изменена'
$devHashAfter = (Get-FileHash $devPath -Algorithm SHA256).Hash
$testHashAfter = (Get-FileHash $testPath -Algorithm SHA256).Hash
if ($devHashBefore -eq $devHashAfter -and $testHashBefore -eq $testHashAfter) {
    Ok 'Рабочие конфигурации dev и test не изменены (эксперимент выполнялся на копиях)'
} else {
    Bad 'Рабочие конфигурации были изменены — нужно восстановить'
}

Write-Host "`n"
Write-Host ("=" * 78) -ForegroundColor Green
Write-Host "  ИТОГ: приложение обнаруживает некорректную конфигурацию, сообщает" -ForegroundColor Green
Write-Host "  о проблеме, регистрирует ошибку в журнале и завершает работу с" -ForegroundColor Green
Write-Host "  ненулевым кодом возврата." -ForegroundColor Green
Write-Host ("=" * 78) -ForegroundColor Green
Write-Host "  Журналы: $reportDir" -ForegroundColor Gray
