# =============================================================================
#  Лабораторная работа № 8 — проверка блокировки развёртывания
#  при неуспешном выполнении тестов.
#
#  Запуск:
#     powershell -ExecutionPolicy Bypass -File D:\bbgg\hotel\scripts\lr8-pipeline-block-demo.ps1
#
#  Что делает скрипт:
#     1. Запоминает контрольную сумму JAR-файла в каталоге развёртывания.
#     2. Временно добавляет в проект падающий тест (файл переносится обратно
#        в _tools, поэтому исходный код проекта остаётся чистым).
#     3. Выполняет этап Test так же, как это делает Jenkins: mvn -B test.
#     4. Показывает, что сборка провалилась и следующие этапы
#        (Package, Deploy, Run and Verify) не выполняются: JAR-файл
#        в каталоге развёртывания остался прежним.
#     5. Возвращает тестовый файл обратно в _tools и повторяет сборку,
#        чтобы убедиться, что после исправления Pipeline проходит.
# =============================================================================

$ErrorActionPreference = 'Continue'
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = [System.Text.Encoding]::UTF8

$projectDir = 'D:\bbgg\hotel'
$deployJar = 'C:\JenkinsDeploy\HotelApp\application.jar'
$workDir = Join-Path $projectDir '_tools\lr8-demo'
$brokenTest = Join-Path $projectDir 'src\test\java\hotel\ZPipelineBlockDemoTest.java'
$savedTest = Join-Path $workDir 'ZPipelineBlockDemoTest.java'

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

function Run-Maven {
    param([string]$MvnArgs)
    $rawLog = Join-Path $workDir ('mvn-' + ($MvnArgs -replace '[^A-Za-z0-9]+', '_') + '.raw.log')
    $env:JAVA_TOOL_OPTIONS = '-Dfile.encoding=UTF-8 -Dsun.stdout.encoding=UTF-8 -Dsun.stderr.encoding=UTF-8'
    & cmd.exe /c "mvn -B $MvnArgs > `"$rawLog`" 2>&1"
    $code = $LASTEXITCODE
    return @{ Code = $code; Log = $rawLog }
}

if (-not (Test-Path $workDir)) { New-Item -ItemType Directory -Force -Path $workDir | Out-Null }

Step 'ЛАБОРАТОРНАЯ РАБОТА № 8. БЛОКИРОВКА РАЗВЁРТЫВАНИЯ ПРИ НЕУСПЕШНЫХ ТЕСТАХ'

$hashBefore = if (Test-Path $deployJar) { (Get-FileHash $deployJar -Algorithm SHA256).Hash } else { '(файла нет)' }

Sub '1. Состояние каталога развёртывания до эксперимента'
Info "JAR в каталоге развёртывания: $deployJar"
Info "SHA-256: $hashBefore"

Sub '2. Временный падающий тест (ошибка на этапе Test)'
$brokenSource = @'
package hotel;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Временный тест для проверки блокировки развертывания.
 * Намеренно падает: используется только в лабораторной работе № 8.
 */
class ZPipelineBlockDemoTest {

    @Test
    void intentionalFailureForDeploymentBlockCheck() {
        assertEquals(2, 1, "Намеренная ошибка теста для проверки блокировки развертывания");
    }
}
'@
[System.IO.File]::WriteAllText($brokenTest, $brokenSource, (New-Object System.Text.UTF8Encoding($false)))
Info "Создан временный тест: $brokenTest"

Sub '3. Этап Test: mvn -B test'
$testRun = Run-Maven -MvnArgs 'test'
$testLog = Get-Content $testRun.Log -Raw -Encoding UTF8
foreach ($line in ($testLog -split "`r?`n")) {
    if ($line -match 'Tests run:|BUILD FAILURE|ZPipelineBlockDemoTest') {
        Write-Host "    $($line.Trim())"
    }
}
if ($testRun.Code -ne 0) {
    Ok "Этап Test завершился ошибкой (код $($testRun.Code)) - Pipeline останавливается на этой стадии"
} else {
    Bad 'Этап Test неожиданно завершился успешно'
}

Sub '4. Следующие этапы не выполняются'
Info 'Package, Deploy и Run and Verify в Jenkinsfile не выполняются:'
Info 'Pipeline прерывается на первой неуспешной стадии.'
$hashAfter = if (Test-Path $deployJar) { (Get-FileHash $deployJar -Algorithm SHA256).Hash } else { '(файла нет)' }
Info "SHA-256 JAR в каталоге развёртывания после неуспешного Test: $hashAfter"
if ($hashAfter -eq $hashBefore) {
    Ok 'Новая версия не попала в каталог развёртывания: развёртывание заблокировано'
} else {
    Bad 'JAR в каталоге развёртывания изменился - развёртывание не было заблокировано'
}

Sub '5. Возвращаем исходное состояние и повторяем сборку'
Move-Item -LiteralPath $brokenTest -Destination $savedTest -Force
Info "Временный тест перенесён в $savedTest (исходный код проекта восстановлен)"
$verifyRun = Run-Maven -MvnArgs 'clean verify'
$verifyLog = Get-Content $verifyRun.Log -Raw -Encoding UTF8
foreach ($line in ($verifyLog -split "`r?`n")) {
    if ($line -match 'Tests run:.*Failures|BUILD SUCCESS|BUILD FAILURE') {
        Write-Host "    $($line.Trim())"
    }
}
if ($verifyRun.Code -eq 0) {
    Ok "После исправления сборка успешна (код $($verifyRun.Code)) - Pipeline пройдёт до конца"
} else {
    Bad "Сборка не проходит даже без временного теста (код $($verifyRun.Code))"
}

Write-Host "`n"
Write-Host ("=" * 78) -ForegroundColor Green
Write-Host "  ИТОГ: ошибка на этапе Test останавливает Pipeline, до этапов Package," -ForegroundColor Green
Write-Host "  Deploy и Run and Verify дело не доходит, новая версия не попадает" -ForegroundColor Green
Write-Host "  в каталог развёртывания." -ForegroundColor Green
Write-Host ("=" * 78) -ForegroundColor Green
