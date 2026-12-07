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

- Служба `jenkins` (D:\10K\jenkins.exe, WinSW): основной инстанс. Запускать **только как службу Windows** от LocalSystem — `JENKINS_HOME=C:\ProgramData\Jenkins\.jenkins`, webroot `C:\ProgramData\Jenkins\war`, WAR `D:\10K\jenkins.war`, `--httpPort=8080` (слушает 0.0.0.0, доступен по `http://localhost:8080`). StartType: Manual (было Disabled).
- Запуск/остановка основного инстанса: `scripts\start-jenkins-service.ps1` (сам поднимает UAC, ждёт ответа HTTP), остановка — тот же скрипт с `-Stop`. Вручную `java -jar jenkins.war` из-под пользователя — **нельзя** (см. журнал проблем, запись 2026-12-07).
- Job `Lab8-Hotel` создан вручную: `C:\ProgramData\Jenkins\.jenkins\jobs\Lab8-Hotel\config.xml` (Pipeline script from SCM, ветка `*/main`, параметр `ENVIRONMENT`, SCM-триггер `H/2 * * * *`).
- Job `Lab7-Hotel` создан вручную: `C:\ProgramData\Jenkins\.jenkins\jobs\Lab7-Hotel\config.xml` (Pipeline script from SCM, ветка `*/main`, файл `Jenkinsfile.lab7`, параметр `ENVIRONMENT`, SCM-триггер `H/2 * * * *`). ЛР № 7 и ЛР № 8 — два независимых пайплайна.
- Новый job в `JENKINS_HOME` подхватывается **только при перезапуске службы** — «Reload Configuration from Disk» требует прав администратора, а пароль администратора Jenkins недоступен (см. журнал проблем, запись 2026-12-07).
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

[2026-12-07] Проблема: ручной запуск `java -jar D:\10K\jenkins.war --httpPort=8080` от обычного пользователя падал на старте — `SEVERE hudson.util.BootFailure#publish: Failed to initialize Jenkins` → `java.nio.file.AccessDeniedException: C:\ProgramData\Jenkins\.jenkins\config.xml`. Причина: файлы `JENKINS_HOME` созданы службой от SYSTEM, у `BUILTIN\Пользователи` нет прав на **замену** файлов (нужен `FILE_DELETE`), поэтому `AtomicFileWriter` не может сохранить `config.xml` и Jenkins не инициализируется (в логе при этом нет ни слова о правах — ошибка выглядит как «случайный» BootFailure) → Решение: основной Jenkins поднимать **только службой Windows** `jenkins` (WinSW, LocalSystem, `--httpPort=8080`, webroot `C:\ProgramData\Jenkins\war`), вручную из Java не запускать. Служба была Stopped/Disabled → `Set-Service jenkins -StartupType Manual` + `Start-Service jenkins` (нужны права администратора; скрипт сам запрашивает UAC через `Start-Process -Verb RunAs`). Скрипт: `scripts/start-jenkins-service.ps1`. Проверено: `Jenkins is fully up and running`, HTTP 200 на `http://localhost:8080/login`, AccessDeniedException в текущем запуске — 0.

[2026-12-07] Проблема: новый job, созданный вручную в `C:\ProgramData\Jenkins\.jenkins\jobs\<Имя>\config.xml`, не появлялся в Jenkins — HTTP на `/job/<Имя>/` давал 403, как и для несуществующего job'а, а в каталоге job'а не было `nextBuildNumber` и папки `builds` → Причина: Jenkins читает список job'ов из каталога только при старте; «Reload Configuration from Disk» требует прав администратора, а пароль администратора Jenkins недоступен (вход только через логин администратора) → Решение: после создания job'а перезапускать службу `jenkins` (`scripts/start-jenkins-service.ps1 -Restart`) и проверять по сервисному логу `D:\10K\jenkins.err.log`: появляется строка `SCM changes detected in <Имя>. Triggering #1`. Проверено на `Lab7-Hotel`.

[2026-12-07] Проблема: этап `Invalid Config` в `Jenkinsfile.lab7` падал — сначала `java.lang.NoSuchMethodError: No such DSL method 'configValue' found among steps [...]` (замыкание `configValue` было объявлено в блоке `script` другого этапа `Run Environments`), после исправления — `java.io.NotSerializableException: java.util.regex.Matcher`, затем — `org.jenkinsci.plugins.scriptsecurity.sandbox.RejectedAccessException: Scripts not permitted to use staticMethod org.codehaus.groovy.runtime.DefaultGroovyMethods findAll java.lang.String java.lang.String` → Причины: (1) в Declarative Pipeline у каждого `stage` своя область видимости — блок `script` — отдельный замыкающий объект, переменные и замыкания из одного этапа в другой не попадают; (2) Jenkins сериализует состояние скрипта на паузах между шагами — объект `Matcher` не сериализуется; (3) Groovy-песочница Jenkins запрещает `String.findAll(String)` (в отличие от оператора `=~`) → Решение: объявлять замыкания в том этапе, где они используются; не хранить в переменных пайплайна объекты `Matcher` и прочие несериализуемые; разбирать конфигурацию простыми строковыми операциями (`split`, `startsWith`, `substring`, `trim`, `matches`) — они разрешены песочницей. Проверено: сборка `Lab7-Hotel` — SUCCESS.

[2026-12-07] Проблема: PowerShell-скрипт `.ps1` с кириллицей, сохранённый в UTF-8 **без BOM**, не разбирался: `ParserError: The ampersand (&) character is not allowed` — PowerShell 5.1 читал файл в системной кодировке CP1251, и «умная кавычка», возникшая из байтов UTF-8, разрывала строковый литерал → Решение: любой `.ps1` с не-ASCII сохранять в UTF-8 **с BOM** (проверка: первые байты `EF BB BF`). Скрипт `scripts/lr7-secret-check.ps1` и `_tools/sim_lab7_pipeline.ps1` — с BOM.
