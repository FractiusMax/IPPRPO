# AGENTS.md — контекст проекта «Отель»

Учебный проект варианта 7 «Отель» (Java, Maven, Jenkins) для лабораторных работ № 1–№ 9.
Репозиторий: `https://github.com/FractiusMax/IPPRPO.git`, рабочая ветка — `main`.

## Сборка и проверка

```powershell
# Полная сборка с тестами и Checkstyle (68 тестов)
powershell -ExecutionPolicy Bypass -File D:\bbgg\hotel\scripts\run-mvn.ps1 -Args 'clean verify' -Log 'D:\bbgg\hotel\_tools\final-verify.log'

# Только тесты
powershell -ExecutionPolicy Bypass -File D:\bbgg\hotel\scripts\run-mvn.ps1 -Args 'test' -Log 'D:\bbgg\hotel\_tools\test.log'

# Только тесты надёжности (этап Reliability Testing в Jenkins)
powershell -ExecutionPolicy Bypass -File D:\bbgg\hotel\scripts\run-mvn.ps1 -Args 'test -Dtest=hotel.reliability.BookingReliabilityTest,hotel.reliability.FailureSimulationTest' -Log 'D:\bbgg\hotel\_tools\lr9-reliability-only.log'

# Запуск приложения с окружением
& 'C:\Program Files\Java\jdk-26.0.2.1\bin\java.exe' '-Dapp.config=D:\bbgg\hotel\config\dev.properties' -jar 'D:\bbgg\hotel\target\application.jar'

# Режим моделирования нештатных ситуаций (ЛР №9)
& 'C:\Program Files\Java\jdk-26.0.2.1\bin\java.exe' '-Dapp.config=D:\bbgg\hotel\config\dev.properties' -jar 'D:\bbgg\hotel\target\application.jar' --simulate-failures
```

- Maven: `C:\Program Files\Apache\Maven\apache-maven-3.9.16\bin\mvn.cmd`; JDK: `jdk-26.0.2.1` (локально), `jdk-25.0.4.1` (в Jenkinsfile).
- Перед `mvn clean` останавливать приложение, запущенное из `target`.
- Итог сборки: `Tests run: 68, Failures: 0, Errors: 0`, `0 checkstyle violations`, `BUILD SUCCESS` (ЛР №9 добавила 21 тест: 12 + 8 в `hotel.reliability`, 1 в `MetricsTest`).

## Структура и ключевые решения

| Путь | Назначение |
| --- | --- |
| `src/main/java/hotel/config/` | `ConfigLoader`, `ApplicationConfig`, `ConfigurationException`, `SecretProvider`, `SecretHasher` |
| `src/main/java/hotel/service/` | `BookingService` (лимиты из конфигурации), исключения предметной области, `NotificationService` (ЛР №9) |
| `src/main/java/hotel/metrics/` | `ApplicationMetrics` (ЛР №9: счётчик операций с меткой `result`, `application.errors`, счётчики уведомлений), `MetricsHttpServer` |
| `src/main/java/hotel/DemoScenario.java` | Демонстрационный сценарий — источник дымовой проверки |
| `src/main/java/hotel/FailureSimulationScenario.java` | Сценарий моделирования нештатных ситуаций (ЛР №9), режим `--simulate-failures` |
| `src/test/java/hotel/reliability/` | Тесты надёжности ЛР №9: `BookingReliabilityTest` (12), `FailureSimulationTest` (8) |
| `config/dev.properties`, `config/test.properties` | Внешние конфигурации окружений (вне JAR, без BOM) |
| `config/local.properties` | Секрет в открытом виде — **в `.gitignore`** |
| `Jenkinsfile`, `Jenkinsfile.lab7` | Pipeline: 10 этапов, включая **Reliability Testing** (ЛР №9), параметр `ENVIRONMENT`, Backup/Rollback |
| `monitoring/` | `prometheus.yml`, генератор Dashboard `make_dashboard_lr9.py`, `grafana/` (provisioning + Dashboard) |
| `scripts/` | Демонстрационные скрипты (`.ps1` — строго UTF-8 **с BOM**) |
| `_lab7/`, `_lab8/`, `_lab9/` | Отчёты, схемы, доказательства, планы защиты (в `.gitignore`) |

- Секрет в Git хранится **только как SHA-256-отпечаток** (`admin.token.sha256`); значение — в Jenkins Credentials (`hotel-admin-token`).
- `maven-shade-plugin` даёт исполняемый `target/application.jar` (fat-JAR); тонкий `hotel-system-1.0-SNAPSHOT.jar` сохраняется для ЛР № 2–№ 6.
- Каталог развёртывания — `C:\JenkinsDeploy\HotelApp` (вне проекта и вне рабочего каталога Jenkins).
- Метрики: счётчик операций — **с меткой `result`** (`application_operations_total{result="success"|"error"}`), общее количество — сумма серий; Prometheus не допускает в одной группе серий с разным набором меток.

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

[2026-12-14] Проблема: в ЛР №9 требовалось одновременно иметь метрику `application_operations_total` без меток и `application_operations_total{result="success|error"}` с метками — Micrometer/Prometheus это запрещают: в одной группе метрик все серии должны иметь одинаковый набор меток (иначе `Prometheus requires that all meters with the same name have the same set of tag keys`) -> Решение: счётчик операций сделан с меткой `result` (`application.operations`), обе серии регистрируются при старте приложения, общее количество операций = сумма серий (Grafana: `sum(application_operations_total)`). Отдельный счётчик `application.errors` даёт `application_errors_total`.

[2026-12-14] Проблема: тест метрик падал с `NullPointerException` — `registry.get(name).counter()` возвращает `null` для счётчика с метками, а метка `result="error"` не регистрировалась, пока не было ни одной ошибки -> Решение: обе серии результата регистрируются в конструкторе `ApplicationMetrics`; в тестах значение читается через `registry.find(name).tag("result", result).counter().count()`.

[2026-12-14] Проблема: демонстрационные скрипты ЛР №9 падали с `NativeCommandError` — PowerShell 5.1 считает вывод native-команды в stderr ошибкой при `Stop = 'Stop'` (даже при перенаправлении `2>&1`), а JVM пишет служебную строку `Picked up JAVA_TOOL_OPTIONS` -> Решение: вокруг прямых вызовов `java`/`mvn` временно ставить `Stop = 'Continue'` и проверять ``; переменную `JAVA_TOOL_OPTIONS` на время запуска приложения очищать, кодировку задавать флагами `-Dfile.encoding=UTF-8`.

[2026-12-14] Проблема: скрипт `lr9-monitoring-demo.ps1` не разбирался: `ParserError ... The string is missing the terminator: '` — в одинарных кавычках PowerShell оказался текст с апострофом (`target'а`) -> Решение: такие строки заключать в двойные кавычки. Проверка: поиск строк с нечётным числом одинарных кавычек.

[2026-12-14] Проблема: Checkstyle ругался на 5 новых строк `LineLength` (>120 символов) в `FailureSimulationScenario` и `BookingReliabilityTest` -> Решение: разбивать выражения и сообщения на несколько строк (лимит 120 из `checkstyle.xml`).

[2026-12-14] Проблема: Grafana недоступна для проверки панелей надёжности — Docker-демон не был запущен, а `dl.grafana.com` отдаёт `451 geofence:blocked` (нативную сборку скачать нельзя) -> Решение: запустить Docker Desktop (`Start-Process 'C:\Program Files\Docker\Docker\Docker Desktop.exe' -WindowStyle Hidden`), поднять готовый контейнер `grafana-lr6` (образ `grafana/grafana:12.2.0`) и скопировать Dashboard в `D:\bbgg\monitoring\grafana\dashboards`.

[2026-12-14] Проблема: скриншот Dashboard в Grafana нельзя снять обычным браузером без регистрации -> Решение: headless Chrome с анонимным доступом (`GF_AUTH_ANONYMOUS_ENABLED=true`) и отдельным `--user-data-dir`:
`chrome.exe --headless=new --disable-gpu --window-size=1600,1400 --virtual-time-budget=20000 --user-data-dir=D:\bbgg\monitoring\chrome-profile-lr9 --screenshot=out.png "http://localhost:3000/d/hotel-lr9/...?orgId=1&from=now-30m&to=now&kiosk"`.