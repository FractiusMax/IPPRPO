pipeline {
    agent any

    // ЛР №7 и ЛР №8. Параметр окружения: одно значение на весь запуск.
    // Значение передаётся в приложение через -Dapp.config, поэтому
    // исходный код приложения не меняется при смене окружения.
    parameters {
        choice(
            name: 'ENVIRONMENT',
            choices: ['dev', 'test'],
            description: 'Окружение конфигурации приложения: dev или test'
        )
    }

    environment {
        // Полные пути: Jenkins не наследует пользовательские переменные PATH.
        MAVEN = 'C:\\Program Files\\Apache\\Maven\\apache-maven-3.9.16\\bin\\mvn.cmd'
        JAVA_EXE = 'C:\\Program Files\\Java\\jdk-25.0.4.1\\bin\\java.exe'
        // Каталог развертывания находится ВНЕ рабочего каталога Jenkins,
        // который очищается перед каждой сборкой.
        DEPLOY_DIR = 'C:\\JenkinsDeploy\\HotelApp'
        APP_JAR_NAME = 'application.jar'
    }

    post {
        success {
            echo "Pipeline finished: SUCCESS (окружение '${params.ENVIRONMENT}')"
        }
        failure {
            echo "Pipeline finished: FAILURE (окружение '${params.ENVIRONMENT}')"
        }
    }

    stages {
        // Checkout — выполняется SCM-плагином Jenkins (Pipeline script from SCM):
        // Job забирает код из Git-репозитория по указанному Repository URL
        // и ветке, после чего Jenkinsfile берётся из корня этого checkout.
        stage('Checkout') {
            steps {
                echo 'Stage: Checkout -> SCM plugin (Pipeline script from SCM)'
                echo "GIT_URL    = ${env.GIT_URL}"
                echo "GIT_BRANCH = ${env.GIT_BRANCH}"
                echo "GIT_COMMIT = ${env.GIT_COMMIT}"
                bat 'chcp 65001 >nul & dir /B'
            }
        }

        stage('Build') {
            environment {
                // JAVA_TOOL_OPTIONS наследуется всеми JVM, которые запускает
                // Maven, включая отдельный процесс тестов surefire.
                // Флаги -D в командной строке Maven действуют только на сам
                // Maven, поэтому кириллица из тестов попадала в Console
                // Output в системной кодировке.
                JAVA_TOOL_OPTIONS = '-Dfile.encoding=UTF-8 -Dsun.stdout.encoding=UTF-8 -Dstderr.encoding=UTF-8'
            }
            steps {
                echo 'Stage: Build -> mvn clean compile'
                bat 'chcp 65001 >nul & "C:\\Program Files\\Apache\\Maven\\apache-maven-3.9.16\\bin\\mvn.cmd" -B -Dfile.encoding=UTF-8 -Dsun.stdout.encoding=UTF-8 -Dsun.stderr.encoding=UTF-8 -DskipTests clean compile'
            }
        }

        // ЛР №5. Отдельный этап статического анализа.
        // Команда соответствует настройке maven-checkstyle-plugin в pom.xml:
        // goal check использует файл правил checkstyle.xml и завершает сборку
        // с ошибкой при обнаружении нарушений.
        stage('Static Analysis') {
            environment {
                JAVA_TOOL_OPTIONS = '-Dfile.encoding=UTF-8 -Dsun.stdout.encoding=UTF-8 -Dstderr.encoding=UTF-8'
            }
            steps {
                echo 'Stage: Static Analysis -> mvn checkstyle:check'
                bat 'chcp 65001 >nul & "C:\\Program Files\\Apache\\Maven\\apache-maven-3.9.16\\bin\\mvn.cmd" -B -Dfile.encoding=UTF-8 -Dsun.stdout.encoding=UTF-8 -Dsun.stderr.encoding=UTF-8 checkstyle:check'
            }
        }

        stage('Test') {
            environment {
                JAVA_TOOL_OPTIONS = '-Dfile.encoding=UTF-8 -Dsun.stdout.encoding=UTF-8 -Dstderr.encoding=UTF-8'
            }
            steps {
                echo 'Stage: Test -> mvn test'
                bat 'chcp 65001 >nul & "C:\\Program Files\\Apache\\Maven\\apache-maven-3.9.16\\bin\\mvn.cmd" -B -Dfile.encoding=UTF-8 -Dsun.stdout.encoding=UTF-8 -Dsun.stderr.encoding=UTF-8 test'
            }
        }

        // ЛР №9. Проверки надёжности: запускаются только тесты надёжности
        // из пакета hotel.reliability (негативные сценарии, граничные
        // значения, моделирование сбоев и восстановление после ошибок).
        // Этап расположен ДО Package и Deploy: если проверки надёжности
        // завершились неуспешно, Jenkins останавливает выполнение Pipeline,
        // и неуспешная версия приложения не разворачивается.
        stage('Reliability Testing') {
            environment {
                JAVA_TOOL_OPTIONS = '-Dfile.encoding=UTF-8 -Dsun.stdout.encoding=UTF-8 -Dstderr.encoding=UTF-8'
            }
            steps {
                echo 'Stage: Reliability Testing -> mvn test -Dtest=hotel.reliability.BookingReliabilityTest,hotel.reliability.FailureSimulationTest'
                bat 'chcp 65001 >nul & "C:\\Program Files\\Apache\\Maven\\apache-maven-3.9.16\\bin\\mvn.cmd" -B -Dfile.encoding=UTF-8 -Dsun.stdout.encoding=UTF-8 -Dsun.stderr.encoding=UTF-8 test -Dtest=hotel.reliability.BookingReliabilityTest,hotel.reliability.FailureSimulationTest -Dsurefire.failIfNoSpecifiedTests=true'
                script {
                    def report = 'target\\surefire-reports\\TEST-hotel.reliability.BookingReliabilityTest.xml'
                    bat "chcp 65001 >nul & if not exist \"${report}\" (echo [RELIABILITY FAIL] Отчёт тестов надёжности не найден: ${report} & exit /b 1)"
                    bat "chcp 65001 >nul & findstr /C:\"tests=\" \"${report}\" > nul"
                    echo '[RELIABILITY OK] Дополнительные тесты надёжности выполнены и прошли успешно'
                }
            }
        }

        stage('Package') {
            environment {
                JAVA_TOOL_OPTIONS = '-Dfile.encoding=UTF-8 -Dsun.stdout.encoding=UTF-8 -Dstderr.encoding=UTF-8'
            }
            steps {
                echo 'Stage: Package -> mvn package -DskipTests'
                bat 'chcp 65001 >nul & "C:\\Program Files\\Apache\\Maven\\apache-maven-3.9.16\\bin\\mvn.cmd" -B -Dfile.encoding=UTF-8 -Dsun.stdout.encoding=UTF-8 -Dsun.stderr.encoding=UTF-8 package -DskipTests'
            }
        }

        // ЛР №8. Проверка исполняемого JAR-файла до развёртывания.
        // Проверка и сообщение об успехе - разные команды bat: в cmd.exe
        // команда после блока "if (...)" выполняться не будет.
        stage('Verify JAR') {
            steps {
                script {
                    def jar = "target\\${env.APP_JAR_NAME}"
                    echo "Stage: Verify JAR -> проверка наличия ${jar}"
                    bat "chcp 65001 >nul & if not exist \"${jar}\" (echo [VERIFY FAIL] JAR-файл не найден: ${jar} & exit /b 1)"
                    bat "chcp 65001 >nul & echo [VERIFY OK] JAR-файл найден & dir /B \"${jar}\""
                }
            }
        }

        // ЛР №7. Проверка конфигурации выбранного окружения.
        // Это отдельное действие: конфигурация проверяется до развёртывания,
        // запуск приложения выполняется на следующих этапах.
        stage('Config Check') {
            steps {
                script {
                    def configPath = "config\\${params.ENVIRONMENT}.properties"
                    echo "Stage: Config Check -> проверка конфигурации окружения '${params.ENVIRONMENT}'"
                    echo "Файл конфигурации: ${configPath}"
                    bat "chcp 65001 >nul & if not exist \"${configPath}\" (echo [CONFIG-CHECK FAIL] Файл конфигурации не найден: ${configPath} & exit /b 1)"
                    def status = bat(returnStatus: true, script: "chcp 65001 >nul & \"${env.JAVA_EXE}\" -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 -Dapp.config=\"${configPath}\" -jar \"target\\${env.APP_JAR_NAME}\" --check-config")
                    if (status != 0) {
                        error("Конфигурация окружения '${params.ENVIRONMENT}' отклонена (код завершения ${status})")
                    }
                    echo "[CONFIG-CHECK OK] Конфигурация окружения '${params.ENVIRONMENT}' загружена и корректна"
                }
            }
        }

        // ЛР №8. Развёртывание: резервная копия, копирование JAR-файла
        // и конфигураций в каталог развёртывания.
        stage('Deploy') {
            steps {
                script {
                    def deploy = env.DEPLOY_DIR
                    def jar = "target\\${env.APP_JAR_NAME}"
                    echo "Stage: Deploy -> каталог развёртывания ${deploy}"

                    // 1. Проверка артефакта и конфигураций ДО копирования.
                    bat "chcp 65001 >nul & if not exist \"${jar}\" (echo [DEPLOY FAIL] Артефакт ${jar} не найден & exit /b 1)"
                    bat "chcp 65001 >nul & if not exist \"config\\dev.properties\" (echo [DEPLOY FAIL] Файл config\\dev.properties не найден & exit /b 1)"
                    bat "chcp 65001 >nul & if not exist \"config\\test.properties\" (echo [DEPLOY FAIL] Файл config\\test.properties не найден & exit /b 1)"

                    // 2. Подготовка структуры каталога развёртывания.
                    bat "chcp 65001 >nul & if not exist \"${deploy}\" mkdir \"${deploy}\" & if not exist \"${deploy}\\config\" mkdir \"${deploy}\\config\" & if not exist \"${deploy}\\backup\" mkdir \"${deploy}\\backup\" & echo [DEPLOY] Структура каталога развертывания готова"

                    // 3. Сохранение предыдущей версии (Backup).
                    // Служебный вывод copy (cmd.exe печатает его в системной
                    // кодировке) отключается через > nul, результат выводится
                    // собственной меткой.
                    bat "chcp 65001 >nul & if exist \"${deploy}\\${env.APP_JAR_NAME}\" (echo [DEPLOY] Сохраняю предыдущую версию в backup & copy /Y \"${deploy}\\${env.APP_JAR_NAME}\" \"${deploy}\\backup\\previous-application.jar\" > nul & echo [DEPLOY] Резервная копия создана) else (echo [DEPLOY] Предыдущей версии нет - первое развертывание)"

                    // 4. Копирование результата сборки и конфигураций.
                    bat "chcp 65001 >nul & copy /Y \"${jar}\" \"${deploy}\\${env.APP_JAR_NAME}\" > nul & echo [DEPLOY] ${env.APP_JAR_NAME} скопирован в каталог развертывания"
                    bat "chcp 65001 >nul & copy /Y \"config\\dev.properties\" \"${deploy}\\config\\dev.properties\" > nul & copy /Y \"config\\test.properties\" \"${deploy}\\config\\test.properties\" > nul & echo [DEPLOY] Конфигурации dev и test скопированы"

                    // 5. Проверка, что файлы действительно размещены.
                    bat "chcp 65001 >nul & if not exist \"${deploy}\\${env.APP_JAR_NAME}\" (echo [DEPLOY FAIL] JAR-файл не скопирован в каталог развертывания & exit /b 1)"
                    bat "chcp 65001 >nul & if not exist \"${deploy}\\config\\dev.properties\" (echo [DEPLOY FAIL] dev.properties не скопирован & exit /b 1)"
                    bat "chcp 65001 >nul & if not exist \"${deploy}\\config\\test.properties\" (echo [DEPLOY FAIL] test.properties не скопирован & exit /b 1)"
                    // Вывод dir /B: только имена файлов. Обычный dir печатает
                    // локализованные заголовки в системной кодировке, и они
                    // нечитаемы в Console Output Jenkins.
                    bat "chcp 65001 >nul & echo [DEPLOY OK] Файлы размещены в каталоге развертывания & dir /B \"${deploy}\""
                }
            }
        }

        // ЛР №8. Запуск развернутого приложения и проверка результата.
        // Фиктивный секрет передаётся из Jenkins Credentials: в консоли Jenkins
        // значение не выводится, в конфигурационных файлах Git его нет.
        stage('Run and Verify') {
            steps {
                script {
                    def deploy = env.DEPLOY_DIR
                    def runLog = "${deploy}\\last-run-${params.ENVIRONMENT}.log"
                    def configFile = "${deploy}\\config\\${params.ENVIRONMENT}.properties"
                    withCredentials([string(credentialsId: 'hotel-admin-token', variable: 'HOTEL_ADMIN_TOKEN')]) {
                        echo "Stage: Run and Verify -> запуск с конфигурацией '${configFile}'"
                        def status = bat(returnStatus: true, script: "chcp 65001 >nul & \"${env.JAVA_EXE}\" -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 -Dapp.config=\"${configFile}\" -Dapp.expected.environment=\"${params.ENVIRONMENT}\" -jar \"${deploy}\\${env.APP_JAR_NAME}\" > \"${runLog}\" 2>&1")
                        bat "chcp 65001 >nul & type \"${runLog}\""
                        if (status != 0) {
                            def rollback = bat(returnStatus: true, script: "chcp 65001 >nul & if exist \"${deploy}\\backup\\previous-application.jar\" (echo [ROLLBACK] Восстанавливаю предыдущую версию & copy /Y \"${deploy}\\backup\\previous-application.jar\" \"${deploy}\\${env.APP_JAR_NAME}\" > nul & echo [ROLLBACK] Предыдущая версия восстановлена) else (echo [ROLLBACK FAIL] Резервная копия отсутствует - откат невозможен & exit /b 1)")
                            if (rollback != 0) {
                                error("Приложение завершилось с кодом ${status}. Откат невозможен: резервная копия предыдущей версии отсутствует")
                            }
                            error("Приложение завершилось с кодом ${status}. Выполнен откат на предыдущую версию")
                        }
                        def marker = bat(returnStatus: true, script: "chcp 65001 >nul & findstr /C:\"[CONFIG] environment=${params.ENVIRONMENT}\" \"${runLog}\" > nul")
                        if (marker != 0) {
                            error("В выводе приложения нет подтверждения загрузки окружения '${params.ENVIRONMENT}'")
                        }
                        echo "[RUN-VERIFY OK] Приложение запущено с конфигурацией '${params.ENVIRONMENT}', проверка результата успешна"
                    }
                }
            }
        }
    }
}
