param(
    [string]$Environment = 'dev',
    [string]$ConfigDir = 'config',
    [string]$RunLog = ''
)

# =============================================================================
#  Лабораторная работа № 7 - проверка административного секрета.
#
#  Секрет приходит из Jenkins Credentials (глобальный credential
#  hotel-admin-token) в переменную окружения HOTEL_ADMIN_TOKEN.
#  В конфигурации окружения хранится только SHA-256 отпечаток секрета.
#
#  Скрипт:
#    1. вычисляет SHA-256 значения секрета из переменной окружения;
#    2. сверяет его с отпечатком admin.token.sha256 из конфигурации;
#    3. (необязательно) проверяет по журналу запуска, что приложение
#       действительно приняло секрет: административная отмена разрешена.
#
#  Значение секрета никогда не выводится в консоль.
#
#  Запуск:
#     powershell -ExecutionPolicy Bypass -File scripts\lr7-secret-check.ps1 -Environment dev
#     powershell -ExecutionPolicy Bypass -File scripts\lr7-secret-check.ps1 -Environment dev -RunLog target\lr7\run-with-secret.log
# =============================================================================

$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = [System.Text.Encoding]::UTF8

$token = $env:HOTEL_ADMIN_TOKEN
if ([string]::IsNullOrWhiteSpace($token)) {
    Write-Host '[SECRET FAIL] Переменная окружения HOTEL_ADMIN_TOKEN не задана: секрет не передан из Jenkins Credentials'
    exit 1
}

$configPath = Join-Path $ConfigDir ("{0}.properties" -f $Environment)
if (-not (Test-Path $configPath)) {
    Write-Host ("[SECRET FAIL] Файл конфигурации не найден: {0}" -f $configPath)
    exit 1
}

$expected = $null
foreach ($line in (Get-Content $configPath -Encoding UTF8)) {
    if ($line -match '^\s*admin\.token\.sha256\s*=\s*([0-9a-fA-F]{64})\s*$') {
        $expected = $matches[1].ToLowerInvariant()
        break
    }
}
if ($null -eq $expected) {
    Write-Host ("[SECRET FAIL] В файле {0} нет отпечатка admin.token.sha256" -f $configPath)
    exit 1
}

$sha = [System.Security.Cryptography.SHA256]::Create()
try {
    $bytes = [System.Text.Encoding]::UTF8.GetBytes($token.Trim())
    $hash = (($sha.ComputeHash($bytes) | ForEach-Object { $_.ToString('x2') }) -join '')
} finally {
    $sha.Dispose()
}

Write-Host ("[SECRET] SHA-256 секрета из Jenkins Credentials: {0}" -f $hash)
Write-Host ("[SECRET] SHA-256 отпечаток в конфигурации {0}: {1}" -f $Environment, $expected)

if ($hash -ne $expected) {
    Write-Host '[SECRET FAIL] Отпечаток секрета не совпадает с admin.token.sha256 из конфигурации окружения'
    exit 1
}
Write-Host '[SECRET OK] Отпечаток секрета совпадает с admin.token.sha256 из конфигурации окружения'

if ($RunLog) {
    if (-not (Test-Path $RunLog)) {
        Write-Host ("[SECRET FAIL] Журнал запуска не найден: {0}" -f $RunLog)
        exit 1
    }
    $text = Get-Content $RunLog -Raw -Encoding UTF8
    if ($text -match 'секрет принят') {
        Write-Host '[SECRET OK] Приложение приняло секрет: административная отмена разрешена'
    } elseif ($text -match 'секрет не передан') {
        Write-Host '[SECRET FAIL] Приложение не получило секрет: административная отмена не выполнена'
        exit 1
    } else {
        Write-Host '[SECRET FAIL] В журнале запуска нет подтверждения приёма секрета'
        exit 1
    }
}

Write-Host '[SECRET OK] Значение секрета не выводится: в Git хранится только SHA-256 отпечаток'
exit 0
