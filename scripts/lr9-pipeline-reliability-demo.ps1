# =============================================================================
#  Лабораторная работа № 9 — проверка остановки Jenkins Pipeline
#  при неуспешных тестах надёжности (часть 6, требование 3).
#  Вариант 7 «Отель».
#
#  Запуск:
#     powershell -ExecutionPolicy Bypass -File D:\bbgg\hotel\scripts\lr9-pipeline-reliability-demo.ps1 -Break
#     ... в Jenkins запустить Pipeline: ожидается FAILURE на этапе
#         Reliability Testing, этапы Package и Deploy не выполняются ...
#     powershell -ExecutionPolicy Bypass -File D:\bbgg\hotel\scripts\lr9-pipeline-reliability-demo.ps1 -Restore
#
#  Ключ -Local проверяет остановку сборки локально (та же команда Maven,
#  что выполняется на этапе Reliability Testing).
#
#  ВАЖНО: скрипт НЕ делает commit и НЕ отправляет изменения в Git:
#  решение о коммите принимает разработчик.
# =============================================================================

param(
    [switch]$Break,
    [switch]$Restore,
    [switch]$Local
)

$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = [System.Text.Encoding]::UTF8

$projectDir = 'D:\bbgg\hotel'
$target = Join-Path $projectDir 'src\test\java\hotel\reliability\BookingReliabilityTest.java'
$backup = "$target.lr9.bak"
$reportDir = Join-Path $projectDir '_tools\lr9-demo\reports'
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)

function Step { param([string]$Text)
    Write-Host "`n"
    Write-Host ("=" * 78) -ForegroundColor Cyan
    Write-Host "  $Text" -ForegroundColor Cyan
    Write-Host ("=" * 78) -ForegroundColor Cyan
}
function Ok { param([string]$Text) Write-Host "  [OK]    $Text" -ForegroundColor Green }
function Bad { param([string]$Text) Write-Host "  [ОШИБКА] $Text" -ForegroundColor Red }
function Info { param([string]$Text) Write-Host "  [i]     $Text" -ForegroundColor Gray }

if (-not (Test-Path $reportDir)) { New-Item -ItemType Directory -Force -Path $reportDir | Out-Null }

if ($Break) {
    Step 'ЛАБОРАТОРНАЯ РАБОТА № 9. НАМЕРЕННОЕ ПАДЕНИЕ ТЕСТА НАДЁЖНОСТИ'
    if (-not (Test-Path $target)) { throw "Файл теста не найден: $target" }
    if (-not (Test-Path $backup)) {
        Copy-Item -LiteralPath $target -Destination $backup -Force
        Ok "Создана резервная копия: $backup"
    }

    $text = [System.IO.File]::ReadAllText($target, [System.Text.Encoding]::UTF8)
    $from = 'assertEquals(stateBefore, repository.findAll().size(), "Состояние не должно изменяться при отказе");'
    $to = 'assertEquals(stateBefore + 1, repository.findAll().size(), "ЛР №9: НАМЕРЕННО СЛОМАННЫЙ ТЕСТ");'
    if ($text -notlike "*$from*") {
        throw "Не найдена строка '$from'. Тест уже изменён вручную — откройте файл и проверьте."
    }
    $text = $text.Replace($from, $to)
    [System.IO.File]::WriteAllText($target, $text, $utf8NoBom)
    Ok 'Тест надёжности намеренно сломан: ожидаемое значение изменено'
    Info 'Теперь сохраните изменение в Git, отправьте в удалённый репозиторий'
    Info 'и запустите Pipeline в Jenkins: этап Reliability Testing должен завершиться'
    Info 'ошибкой, а этапы Package и Deploy — не выполняться.'
}

if ($Restore) {
    Step 'ВОССТАНОВЛЕНИЕ ТЕСТА НАДЁЖНОСТИ'
    if (-not (Test-Path $backup)) {
        Bad "Резервная копия не найдена: $backup. Восстанавливать нечего."
        exit 1
    }
    Copy-Item -LiteralPath $backup -Destination $target -Force
    Ok 'Тест надёжности восстановлен из резервной копии'
    Info 'Повторите запуск Pipeline: все этапы должны завершиться со статусом SUCCESS.'
}

if ($Local) {
    Step 'ЛОКАЛЬНАЯ ПРОВЕРКА ЭТАПА RELIABILITY TESTING'
    $log = Join-Path $reportDir '06-reliability-stage-local.log'
    $env:JAVA_TOOL_OPTIONS = '-Dfile.encoding=UTF-8 -Dsun.stdout.encoding=UTF-8 -Dstderr.encoding=UTF-8'
    Push-Location $projectDir
    & cmd.exe /c "mvn -B test -Dtest=hotel.reliability.BookingReliabilityTest,hotel.reliability.FailureSimulationTest -Dsurefire.failIfNoSpecifiedTests=true > `"$log.raw`" 2>&1"
    $code = $LASTEXITCODE
    Pop-Location
    if (Test-Path "$log.raw") {
        $body = [System.IO.File]::ReadAllText("$log.raw", [System.Text.Encoding]::UTF8)
        [System.IO.File]::WriteAllText($log, $body, $utf8NoBom)
        Remove-Item -LiteralPath "$log.raw" -Force
    }
    $text = ''
    if (Test-Path $log) { $text = Get-Content $log -Raw -Encoding UTF8 }
    foreach ($line in ($text -split "`r?`n")) {
        if ($line -match 'Tests run:|BUILD |FAILURE|expected') { Write-Host "    $line" }
    }
    Write-Host "  Код завершения Maven: $code"
    if ($code -ne 0) {
        Ok 'Этап Reliability Testing завершился ошибкой: Jenkins остановит Pipeline'
        Ok 'до этапов Package, Deploy и Run and Verify (развёртывание не выполняется)'
    } else {
        Ok 'Этап Reliability Testing завершился успешно: Pipeline продолжает выполнение'
    }
    Write-Host "  Журнал: $log"
}

if (-not ($Break -or $Restore -or $Local)) {
    Info 'Укажите ключ: -Break (сломать тест), -Restore (восстановить), -Local (проверка этапа)'
    exit 0
}
exit 0
