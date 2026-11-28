# =============================================================================
#  Лабораторная работа № 8 — демонстрация автоматизированного развертывания.
#  Вариант 7 «Отель».
#
#  Запуск:
#     powershell -ExecutionPolicy Bypass -File D:\bbgg\hotel\scripts\lr8-deploy-demo.ps1
#
#  Скрипт выполняет те же действия, что и этапы Deploy / Run and Verify
#  Jenkinsfile, поэтому результат совпадает с тем, что покажет Jenkins:
#     1. Deploy: резервная копия, копирование JAR-файла и конфигураций;
#     2. Run and Verify: запуск с конфигурацией dev и с конфигурацией test;
#     3. Негативный сценарий A: ошибочная конфигурация -> ошибка запуска;
#     4. Негативный сценарий B: новая версия не проходит проверку запуска ->
#        автоматический откат на предыдущий JAR-файл (контрольные суммы);
#     5. Итоговая структура каталога развертывания.
# =============================================================================

$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = [System.Text.Encoding]::UTF8

$projectDir = 'D:\bbgg\hotel'
$jdkBin = 'C:\Program Files\Java\jdk-26.0.2.1\bin'
$java = Join-Path $jdkBin 'java.exe'
$javac = Join-Path $jdkBin 'javac.exe'
$jarTool = Join-Path $jdkBin 'jar.exe'
$jar = Join-Path $projectDir 'target\application.jar'
$deployDir = 'C:\JenkinsDeploy\HotelApp'
$deployJar = Join-Path $deployDir 'application.jar'
$deployConfig = Join-Path $deployDir 'config'
$deployBackup = Join-Path $deployDir 'backup'
$backupJar = Join-Path $deployBackup 'previous-application.jar'
$workDir = Join-Path $projectDir '_tools\lr8-demo'

# Фиктивный секрет: в Jenkins это значение берётся из Credentials
# (Credentials Binding -> переменная окружения HOTEL_ADMIN_TOKEN).
$env:HOTEL_ADMIN_TOKEN = 'hotel-admin-token-lr7-demo'

function Step { param([string]$Text)
    Write-Host "`n"
    Write-Host ("=" * 78) -ForegroundColor Cyan
    Write-Host "  $Text" -ForegroundColor Cyan
    Write-Host ("=" * 78) -ForegroundColor Cyan
}
function Sub { param([string]$Text) Write-Host "`n  -- $Text --" -ForegroundColor Yellow }
function Ok { param([string]$Text) Write-Host "  [OK]     $Text" -ForegroundColor Green }
function Bad { param([string]$Text) Write-Host "  [ОШИБКА] $Text" -ForegroundColor Red }
function Info { param([string]$Text) Write-Host "  [i]      $Text" -ForegroundColor Gray }

function Show-Lines {
    param([string]$Text, [string]$Pattern)
    foreach ($line in ($Text -split "`r?`n")) {
        if ($line -match $Pattern) { Write-Host "    $line" }
    }
}

function Run-Deployed {
    param([string]$Environment)
    $logFile = Join-Path $deployDir ("last-run-" + $Environment + ".log")
    $configFile = Join-Path $deployConfig ($Environment + '.properties')
    & $java "-Dfile.encoding=UTF-8" "-Dstdout.encoding=UTF-8" "-Dstderr.encoding=UTF-8" `
        "-Dapp.config=$configFile" "-Dapp.expected.environment=$Environment" `
        -jar $deployJar > $logFile 2>&1
    $code = $LASTEXITCODE
    $text = Get-Content $logFile -Raw -Encoding UTF8
    return @{ Code = $code; Text = $text; Log = $logFile }
}

function Deploy-Jar {
    param([string]$SourceJar)
    if (Test-Path $deployJar) {
        Copy-Item -LiteralPath $deployJar -Destination $backupJar -Force
        Write-Host "  [i]      предыдущая версия сохранена в backup\previous-application.jar"
    } else {
        Write-Host "  [i]      предыдущей версии нет - первое развертывание"
    }
    Copy-Item -LiteralPath $SourceJar -Destination $deployJar -Force
    Copy-Item -LiteralPath (Join-Path $projectDir 'config\dev.properties') -Destination (Join-Path $deployConfig 'dev.properties') -Force
    Copy-Item -LiteralPath (Join-Path $projectDir 'config\test.properties') -Destination (Join-Path $deployConfig 'test.properties') -Force
}

if (-not (Test-Path $jar)) {
    Bad "Не найден $jar. Сначала выполните: mvn clean package"
    exit 1
}
if (-not (Test-Path $workDir)) { New-Item -ItemType Directory -Force -Path $workDir | Out-Null }
if (-not (Test-Path $deployDir)) { New-Item -ItemType Directory -Force -Path $deployDir | Out-Null }
if (-not (Test-Path $deployConfig)) { New-Item -ItemType Directory -Force -Path $deployConfig | Out-Null }
if (-not (Test-Path $deployBackup)) { New-Item -ItemType Directory -Force -Path $deployBackup | Out-Null }

Step 'ЛАБОРАТОРНАЯ РАБОТА № 8. АВТОМАТИЗИРОВАННОЕ РАЗВЕРТЫВАНИЕ (вариант 7 «Отель»)'

# ------------------------------------------------------------------ 1 ------
Sub '1. Этап Deploy: резервная копия и копирование файлов'
Deploy-Jar -SourceJar $jar
Ok "JAR-файл и конфигурации размещены в $deployDir"
Get-ChildItem $deployDir -Recurse -File | ForEach-Object {
    Write-Host ("    {0,-46} {1,10:N0} байт" -f $_.FullName.Replace($deployDir, '.'), $_.Length)
}
$buildHash = (Get-FileHash $jar -Algorithm SHA256).Hash
$deployedHash = (Get-FileHash $deployJar -Algorithm SHA256).Hash
Write-Host "  SHA-256 собранного JAR:   $buildHash"
Write-Host "  SHA-256 развернутого JAR: $deployedHash"
if ($buildHash -eq $deployedHash) { Ok 'Развёрнут именно результат сборки (Package), а не ранее скопированный файл' }
else { Bad 'Развернутый файл отличается от результата сборки' }

# ------------------------------------------------------------------ 2 ------
Sub '2. Этап Run and Verify: запуск с конфигурацией dev'
$devRun = Run-Deployed -Environment 'dev'
Write-Host "  Код завершения процесса: $($devRun.Code)"
Show-Lines $devRun.Text '\[CONFIG\] environment=|\[SCENARIO\] booking-created|\[SCENARIO\] capacity-rejected|\[RESULT\]'
if ($devRun.Code -eq 0 -and $devRun.Text -match '\[RESULT\] OK' -and $devRun.Text -match 'environment=dev') {
    Ok 'Проверка запуска с окружением dev успешна'
} else {
    Bad "Проверка запуска с окружением dev не пройдена (код $($devRun.Code))"
}

Sub '3. Этап Run and Verify: запуск с конфигурацией test'
$testRun = Run-Deployed -Environment 'test'
Write-Host "  Код завершения процесса: $($testRun.Code)"
Show-Lines $testRun.Text '\[CONFIG\] environment=|\[SCENARIO\] booking-created|\[SCENARIO\] capacity-rejected|\[RESULT\]'
if ($testRun.Code -eq 0 -and $devRun.Text -match 'room\.max\.guests=2' -and $testRun.Text -match 'room\.max\.guests=4') {
    Ok 'Приложение использует ограничения выбранного окружения (dev и test отличаются)'
} else {
    Bad 'Ограничения окружений не применились'
}

# ------------------------------------------------------------------ 4 ------
Sub '4. Негативный сценарий A: ошибочная конфигурация -> ошибка запуска'
$testConfig = Join-Path $deployConfig 'test.properties'
$goodCopy = Join-Path $workDir 'test.properties.good'
Copy-Item -LiteralPath $testConfig -Destination $goodCopy -Force
$badText = (Get-Content $goodCopy -Encoding UTF8 -Raw) -replace 'room\.max\.guests=4', 'room.max.guests=abc'
[System.IO.File]::WriteAllText($testConfig, $badText, (New-Object System.Text.UTF8Encoding($false)))
$badRun = Run-Deployed -Environment 'test'
Write-Host "  Код завершения процесса: $($badRun.Code)"
Show-Lines $badRun.Text 'CONFIG-ERROR'
if ($badRun.Code -ne 0 -and $badRun.Text -match 'целым числом') {
    Ok "Ошибка конфигурации обнаружена, этап Run and Verify не считается успешным (код $($badRun.Code))"
} else {
    Bad 'Ошибка конфигурации не обнаружена - это неправильно'
}
Copy-Item -LiteralPath $goodCopy -Destination $testConfig -Force
Ok 'Корректная конфигурация восстановлена'

# ------------------------------------------------------------------ 5 ------
Sub '5. Негативный сценарий B: новая версия не проходит проверку -> откат'
Write-Host '  Готовим сломанную версию приложения (Main завершается с ошибкой):'
$brokenSrc = Join-Path $workDir 'broken-src'
New-Item -ItemType Directory -Force -Path $brokenSrc | Out-Null
$brokenMain = @'
package hotel;

public final class Main {

    public static void main(String[] args) {
        System.out.println("[RESULT] FAILED: сломанная версия приложения");
        System.exit(9);
    }
}
'@
[System.IO.File]::WriteAllText((Join-Path $brokenSrc 'Main.java'), $brokenMain, (New-Object System.Text.UTF8Encoding($false)))
& $javac -encoding UTF-8 -cp $jar -d $brokenSrc (Join-Path $brokenSrc 'Main.java')
$brokenJar = Join-Path $workDir 'application-broken.jar'
Copy-Item -LiteralPath $jar -Destination $brokenJar -Force
& $jarTool uf $brokenJar -C $brokenSrc 'hotel/Main.class'
$brokenHash = (Get-FileHash $brokenJar -Algorithm SHA256).Hash
Ok "Сломанная версия подготовлена: $brokenJar"

Write-Host '  Разворачиваем сломанную версию (предыдущая версия сохраняется в backup):'
Deploy-Jar -SourceJar $brokenJar
$brokenRun = Run-Deployed -Environment 'test'
Write-Host "  Код завершения процесса: $($brokenRun.Code)"
Show-Lines $brokenRun.Text '\[RESULT\]'
if ($brokenRun.Code -ne 0) {
    Ok "Новая версия не проходит проверку запуска (код $($brokenRun.Code))"
} else {
    Bad 'Сломанная версия неожиданно завершилась успешно'
}

Write-Host '  Выполняем откат на предыдущую версию:'
if (Test-Path $backupJar) {
    Copy-Item -LiteralPath $backupJar -Destination $deployJar -Force
    Ok 'Предыдущая версия JAR восстановлена из backup'
} else {
    Bad 'Откат невозможен: резервная копия предыдущей версии отсутствует'
}
$restoredHash = (Get-FileHash $deployJar -Algorithm SHA256).Hash
Write-Host "  SHA-256 сломанной версии:   $brokenHash"
Write-Host "  SHA-256 восстановленной:    $restoredHash"
Write-Host "  SHA-256 рабочей версии:     $buildHash"
if ($restoredHash -eq $buildHash -and $restoredHash -ne $brokenHash) {
    Ok 'Восстановлен именно предыдущий рабочий JAR-файл'
} else {
    Bad 'После отката восстановлен не тот файл'
}
$rollbackRun = Run-Deployed -Environment 'test'
Write-Host "  Код завершения после отката: $($rollbackRun.Code)"
Show-Lines $rollbackRun.Text '\[RESULT\]'
if ($rollbackRun.Code -eq 0 -and $rollbackRun.Text -match '\[RESULT\] OK') {
    Ok 'Восстановленная версия снова успешно запускается и проходит проверку'
} else {
    Bad 'Восстановленная версия не запускается'
}

# ------------------------------------------------------------------ 6 ------
Sub '6. Итоговая структура каталога развертывания'
Get-ChildItem $deployDir -Recurse | ForEach-Object {
    $relative = $_.FullName.Replace($deployDir, '')
    if ($_.PSIsContainer) { Write-Host "  [каталог] $relative" }
    else { Write-Host ("  [файл]    {0,-40} {1,10:N0} байт" -f $relative, $_.Length) }
}
Write-Host ""
Ok 'Каталог развертывания находится вне каталога проекта:'
Write-Host "     каталог проекта:        $projectDir"
Write-Host "     каталог развертывания:  $deployDir"

Write-Host "`n"
Write-Host ("=" * 78) -ForegroundColor Green
Write-Host "  ИТОГ: Jenkins автоматически копирует собранный JAR-файл и внешние" -ForegroundColor Green
Write-Host "  конфигурации в каталог развертывания, запускает приложение с" -ForegroundColor Green
Write-Host "  выбранным окружением, проверяет результат и при ошибке запуска" -ForegroundColor Green
Write-Host "  восстанавливает предыдущую версию." -ForegroundColor Green
Write-Host ("=" * 78) -ForegroundColor Green
