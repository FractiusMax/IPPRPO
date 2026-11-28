# =============================================================================
#  Лабораторная работа № 7 — демонстрация управления конфигурацией.
#  Вариант 7 «Отель».
#
#  Запуск:
#     powershell -ExecutionPolicy Bypass -File D:\bbgg\hotel\scripts\lr7-config-demo.ps1
#
#  Скрипт повторяет всё, что проверяется на защите:
#     1. содержимое конфигураций dev и test и их отличия;
#     2. запуск одного и того же JAR с разными конфигурациями;
#     3. изменение внешней конфигурации БЕЗ пересборки JAR;
#     4. ошибочные конфигурации: отсутствующий параметр, неверный тип,
#        недопустимое значение, неподдерживаемое окружение, отсутствующий файл;
#     5. проверка приоритета источников пути (-Dapp.config и APP_CONFIG).
# =============================================================================

$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = [System.Text.Encoding]::UTF8

$projectDir = 'D:\bbgg\hotel'
$java = 'C:\Program Files\Java\jdk-26.0.2.1\bin\java.exe'
$jar = Join-Path $projectDir 'target\application.jar'
$workDir = Join-Path $projectDir '_tools\lr7-demo'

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

function Run-App {
    param([string]$ConfigPath, [string[]]$ExtraArgs = @())
    $outFile = Join-Path $workDir 'last-app-run.log'
    $args = @("-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8")
    if ($ConfigPath) { $args += "-Dapp.config=$ConfigPath" }
    $args += $ExtraArgs
    $args += @('-jar', $jar)
    & $java @args > $outFile 2>&1
    $code = $LASTEXITCODE
    $text = Get-Content $outFile -Raw -Encoding UTF8
    return @{ Code = $code; Text = $text }
}

function Show-Lines {
    param([string]$Text, [string]$Pattern)
    $found = $false
    foreach ($line in ($Text -split "`r?`n")) {
        if ($line -match $Pattern) { Write-Host "    $line"; $found = $true }
    }
    return $found
}

if (-not (Test-Path $jar)) {
    Bad "Не найден $jar. Сначала выполните: mvn clean package"
    exit 1
}
if (-not (Test-Path $workDir)) { New-Item -ItemType Directory -Force -Path $workDir | Out-Null }

Step 'ЛАБОРАТОРНАЯ РАБОТА № 7. УПРАВЛЕНИЕ КОНФИГУРАЦИЕЙ (вариант 7 «Отель»)'

# ------------------------------------------------------------------ 1 ------
Sub '1. Конфигурации окружений dev и test'
$devPath = Join-Path $projectDir 'config\dev.properties'
$testPath = Join-Path $projectDir 'config\test.properties'
foreach ($file in @($devPath, $testPath)) {
    Write-Host "  Файл: $file"
    Get-Content $file -Encoding UTF8 |
        Where-Object { $_ -notmatch '^\s*#' -and $_.Trim() -ne '' } |
        ForEach-Object { Write-Host "    $_" }
    Write-Host ""
}

$devParams = @{}
$testParams = @{}
Get-Content $devPath -Encoding UTF8 | ForEach-Object {
    if ($_ -match '^\s*([^#][^=]*)=(.*)$') { $devParams[$matches[1].Trim()] = $matches[2].Trim() }
}
Get-Content $testPath -Encoding UTF8 | ForEach-Object {
    if ($_ -match '^\s*([^#][^=]*)=(.*)$') { $testParams[$matches[1].Trim()] = $matches[2].Trim() }
}
$diff = @()
foreach ($key in $devParams.Keys) {
    if ($devParams[$key] -ne $testParams[$key]) {
        $diff += "$key : dev=$($devParams[$key]) -> test=$($testParams[$key])"
    }
}
Write-Host "  Отличия конфигураций (требование: минимум два параметра):"
$diff | ForEach-Object { Write-Host "    $_" }
if ($diff.Count -ge 2) { Ok "Конфигурации отличаются по $($diff.Count) параметрам" }
else { Bad "Конфигурации должны отличаться минимум по двум параметрам" }

# ------------------------------------------------------------------ 2 ------
Sub '2. Один и тот же JAR, разные конфигурации'
$devRun = Run-App -ConfigPath $devPath
$testRun = Run-App -ConfigPath $testPath
Write-Host "  Запуск с dev.properties (код завершения $($devRun.Code)):"
Show-Lines $devRun.Text '\[CONFIG\] environment=|\[SCENARIO\] booking-created|\[RESULT\]' | Out-Null
Write-Host ""
Write-Host "  Запуск с test.properties (код завершения $($testRun.Code)):"
Show-Lines $testRun.Text '\[CONFIG\] environment=|\[SCENARIO\] booking-created|\[RESULT\]' | Out-Null
Write-Host ""
if ($devRun.Text -match 'room\.max\.guests=2' -and $testRun.Text -match 'room\.max\.guests=4') {
    Ok "Приложение использует разные ограничения из разных файлов конфигурации"
} else {
    Bad "Ограничения окружений не применились"
}

# ------------------------------------------------------------------ 3 ------
Sub '3. Изменение внешней конфигурации БЕЗ пересборки JAR'
$jarHashBefore = (Get-FileHash $jar -Algorithm SHA256).Hash
$copyPath = Join-Path $workDir 'dev-changed.properties'
$copyText = Get-Content $devPath -Encoding UTF8 -Raw
$copyText = $copyText -replace 'room\.max\.guests=2', 'room.max.guests=5'
$copyText = $copyText -replace 'booking\.min\.nights=2', 'booking.min.nights=3'
[System.IO.File]::WriteAllText($copyPath, $copyText, (New-Object System.Text.UTF8Encoding($false)))
$changedRun = Run-App -ConfigPath $copyPath
$jarHashAfter = (Get-FileHash $jar -Algorithm SHA256).Hash
Write-Host "  Изменённый файл: $copyPath (room.max.guests=5, booking.min.nights=3)"
Show-Lines $changedRun.Text '\[CONFIG\] room\.max|\[CONFIG\] booking\.min|\[RESULT\]' | Out-Null
Write-Host ""
Write-Host "  SHA-256 JAR до запуска:    $jarHashBefore"
Write-Host "  SHA-256 JAR после запуска: $jarHashAfter"
if ($jarHashBefore -eq $jarHashAfter) { Ok "JAR-файл не пересобирался и не изменился" }
else { Bad "JAR-файл изменился - конфигурация не может быть внешней" }
if ($changedRun.Text -match 'room\.max\.guests=5') {
    Ok "Изменённая внешняя конфигурация сразу применена при следующем запуске"
} else {
    Bad "Изменённая конфигурация не применилась"
}

# ------------------------------------------------------------------ 4 ------
Sub '4. Ошибочные конфигурации (ожидается понятная ошибка, а не подмена значения)'

function Test-BrokenConfig {
    param([string]$Name, [string]$Content, [string]$Expected)
    $path = Join-Path $workDir ($Name + '.properties')
    [System.IO.File]::WriteAllText($path, $Content, (New-Object System.Text.UTF8Encoding($false)))
    $run = Run-App -ConfigPath $path
    $line = ($run.Text -split "`r?`n" | Where-Object { $_ -match 'CONFIG-ERROR' } | Select-Object -First 1)
    Write-Host "  [$Name] код завершения = $($run.Code)"
    if ($line) { Write-Host "    $line" }
    if ($run.Code -ne 0 -and $run.Text -match [regex]::Escape($Expected)) {
        Ok "[$Name] ошибка обнаружена корректно"
    } else {
        Bad "[$Name] ожидалась ошибка: $Expected"
    }
}

$base = Get-Content $devPath -Encoding UTF8 -Raw
Test-BrokenConfig -Name 'missing-parameter' -Expected 'room.max.guests' `
    -Content ($base -replace '(?m)^room\.max\.guests=.*\r?\n', '')
Test-BrokenConfig -Name 'wrong-type' -Expected 'целым числом' `
    -Content ($base -replace 'room\.max\.guests=2', 'room.max.guests=abc')
Test-BrokenConfig -Name 'wrong-value' -Expected 'не меньше 1' `
    -Content ($base -replace 'room\.max\.guests=2', 'room.max.guests=0')
Test-BrokenConfig -Name 'unknown-environment' -Expected 'Неподдерживаемое окружение' `
    -Content ($base -replace 'app\.environment=dev', 'app.environment=staging')
Test-BrokenConfig -Name 'empty-value' -Expected 'пустым значением' `
    -Content ($base -replace 'app\.name=HotelSystem', 'app.name=')

$missingRun = Run-App -ConfigPath (Join-Path $workDir 'no-such-file.properties')
Write-Host "  [missing-file] код завершения = $($missingRun.Code)"
Show-Lines $missingRun.Text 'CONFIG-ERROR' | Out-Null
if ($missingRun.Code -eq 2 -and $missingRun.Text -match 'не найден') {
    Ok '[missing-file] отсутствие файла конфигурации обнаружено корректно'
} else {
    Bad '[missing-file] ожидалась ошибка об отсутствии файла'
}

$noPathRun = Run-App -ConfigPath $null
Write-Host "  [path-not-specified] код завершения = $($noPathRun.Code)"
Show-Lines $noPathRun.Text 'CONFIG-ERROR' | Out-Null
if ($noPathRun.Code -eq 2 -and $noPathRun.Text -match 'не задан') {
    Ok '[path-not-specified] незаданный путь к конфигурации обнаружен корректно'
} else {
    Bad '[path-not-specified] ожидалась ошибка о незаданном пути'
}

# ------------------------------------------------------------------ 5 ------
Sub '5. Приоритет источников: -Dapp.config важнее APP_CONFIG'
$env:APP_CONFIG = $testPath
$priorityRun = Run-App -ConfigPath $devPath
Remove-Item Env:\APP_CONFIG
if ($priorityRun.Text -match 'environment=dev') {
    Ok 'Системное свойство -Dapp.config имеет приоритет над переменной окружения APP_CONFIG'
} else {
    Bad 'Приоритет источников пути не соблюдён'
}

Write-Host "`n"
Write-Host ("=" * 78) -ForegroundColor Green
Write-Host "  ИТОГ: конфигурация отделена от кода, приложение работает с любым" -ForegroundColor Green
Write-Host "  из двух окружений без пересборки, ошибочная конфигурация не" -ForegroundColor Green
Write-Host "  подменяется значениями по умолчанию." -ForegroundColor Green
Write-Host ("=" * 78) -ForegroundColor Green
