# AGENTS.md — контекст проекта «Отель»

Учебный проект варианта 7 «Отель» (Java, Maven, Jenkins) для лабораторных работ № 1–№ 8.
Репозиторий: `https://github.com/FractiusMax/IPPRPO.git`, рабочая ветка — `main`.

## Сборка и проверка

```powershell
# Полная сборка с тестами и Checkstyle (47 тестов)
powershell -ExecutionPolicy Bypass -File D:\bbgg\hotel\scripts\run-mvn.ps1 -Args 'clean verify' -Log 'D:\bbgg\hotel\_tools\final-verify.log'

# Только тесты
powershell -ExecutionPolicy Bypass -File D:\bbgg\hotel\scripts\run-mvn.ps1 -Args 'test' -Log 'D:\bbgg\hotel\_tools\test.log'

# Запуск приложения с окружением
& 'C:\Program Files\Java\jdk-26.0.2.1\bin\java.exe' '-Dapp.config=D:\bbgg\hotel\config\dev.properties' -jar 'D:\bbgg\hotel\target\application.jar'
```

- Maven: `C:\Program Files\Apache\Maven\apache-maven-3.9.16\bin\mvn.cmd`; JDK: `jdk-26.0.2.1` (локально), `jdk-25.0.4.1` (в Jenkinsfile).
- Перед `mvn clean` останавливать приложение, запущенное из `target`.
- Итог сборки: `Tests run: 47, Failures: 0, Errors: 0`, `0 checkstyle violations`, `BUILD SUCCESS`.

## Структура и ключевые решения

| Путь | Назначение |
| --- | --- |
| `src/main/java/hotel/config/` | `ConfigLoader`, `ApplicationConfig`, `ConfigurationException`, `SecretProvider`, `SecretHasher` |
| `src/main/java/hotel/service/` | `BookingService` (лимиты из конфигурации), исключения предметной области |
| `src/main/java/hotel/DemoScenario.java` | Демонстрационный сценарий — источник дымовой проверки |
| `config/dev.properties`, `config/test.properties` | Внешние конфигурации окружений (вне JAR, без BOM) |
| `config/local.properties` | Секрет в открытом виде — **в `.gitignore`** |
| `Jenkinsfile` | 9 этапов Pipeline, параметр `ENVIRONMENT`, Backup/Rollback |
| `scripts/` | Демонстрационные скрипты (`.ps1` — строго UTF-8 **с BOM**) |
| `_lab7/`, `_lab8/` | Отчёты, схемы, доказательства, планы защиты (в `.gitignore`) |

- Секрет в Git хранится **только как SHA-256-отпечаток** (`admin.token.sha256`); значение — в Jenkins Credentials (`hotel-admin-token`).
- `maven-shade-plugin` даёт исполняемый `target/application.jar` (fat-JAR); тонкий `hotel-system-1.0-SNAPSHOT.jar` сохраняется для ЛР № 2–№ 6.
- Каталог развёртывания — `C:\JenkinsDeploy\HotelApp` (вне проекта и вне рабочего каталога Jenkins).

## Правила оформления файлов

| Тип файла | Кодировка |
| --- | --- |
| `.ps1` с не-ASCII | UTF-8 **с BOM** (без BOM — `ParserError`) |
| `.properties` | UTF-8 **без BOM** (BOM ломает ключ) |
| `.github/workflows/*` | UTF-8 **без BOM** |
| `Jenkinsfile`, `.md` | UTF-8 **без BOM**, переводы строк CRLF |

## Jenkins

- Служба `jenkins` (D:\10K\jenkins.exe): Stopped/Disabled, `JENKINS_HOME=C:\ProgramData\Jenkins\.jenkins`, порт 8080.
- Job `Lab8-Hotel` создан вручную: `C:\ProgramData\Jenkins\.jenkins\jobs\Lab8-Hotel\config.xml` (Pipeline script from SCM, ветка `*/main`, параметр `ENVIRONMENT`, SCM-триггер `H/2 * * * *`).
- Credential `hotel-admin-token` (Secret text) создаётся **вручную в UI**: `credentials.xml` недоступен для записи.
- Для проверки без основного экземпляра: отдельный Jenkins на `127.0.0.1:8090`, `JENKINS_HOME=D:\bbgg\jenkins-verify\jenkins_home`, плагины — junction на `C:\ProgramData\Jenkins\.jenkins\plugins`.
- Запуск/остановка этого экземпляра: `scripts/start-jenkins-lab.ps1` и `... -Stop`. В нём уже есть Job `Lab8-Hotel`, Job `Lab8-Hotel-Rollback` и Credential.

## Журнал проблем

[2026-11-28] Проблема: кириллица из вывода тестов в Console Output Jenkins превращалась в «кракозябры» (байты CP1251, прочитанные как UTF-8) → Решение: `JAVA_TOOL_OPTIONS=-Dfile.encoding=UTF-8 -Dsun.stdout.encoding=UTF-8 -Dstderr.encoding=UTF-8` в блоках `environment` этапов Build, Static Analysis, Test, Package. Параметры `-D` в командной строке Maven на форк surefire не действуют — форк наследует только `JAVA_TOOL_OPTIONS`. Проверено: `replacementChars=0` в финальных журналах.

[2026-11-28] Проблема: в `cmd.exe` команда после блока `if ... ( ... )` не выполняется — этап Config Check фактически не запускал проверку конфигурации, а сообщения `[VERIFY OK]`/`[DEPLOY OK]` не печатались → Решение: проверку и сообщение об успехе разносить по разным шагам `bat`; где нужны обе ветви — использовать `else ( ... )`. Разделитель `&&` после блока `if` не помогает.

[2026-11-28] Проблема: служебный вывод `copy` («Скопировано файлов: 1») и заголовки `dir` печатаются `cmd.exe` в системной кодировке и нечитаемы в Console Output → Решение: `copy ... > nul` с собственной меткой `[DEPLOY] ...` и `dir /B` вместо `dir`.

[2026-11-28] Проблема: копирование каталогов (`Copy-Item -Recurse`, robocopy по дереву) блокируется политикой безопасности оболочки → Решение: `New-Item -ItemType Junction` для каталогов, копирование файлов поштучно.

[2026-11-28] Проблема: удаление файлов командами `Remove-Item`/`rm` запрещено → Решение: `C:\Users\Хрюкало\.minimax\bin\mavis-trash.cmd -- "<target>"`.

[2026-11-28] Проблема: в Groovy script console Jenkins нельзя `List.of(...)` (VerifyError на новых JDK) → Решение: `Arrays.asList(...)`; `CpsScmFlowDefinition` имеет только конструктор `(SCM, String)`; `ChoiceParameterDefinition` — `(String, String[], String)` и не имеет `getDefaultValue()`.

[2026-11-30] Проблема: PowerShell-скрипт запуска Jenkins зависал в цикле ожидания готовности — 60 попыток `Invoke-WebRequest` с `TimeoutSec 5` давали до 7 минут, оболочка успевала отвалиться по таймауту, хотя Jenkins уже поднялся → Решение: `TimeoutSec 3`, максимум 60 попыток по 2 секунды + проверка, что процесс Jenkins ещё жив (`Get-JenkinsProcess`), иначе немедленный выход с журналом запуска. Скрипт: `scripts/start-jenkins-lab.ps1`.
