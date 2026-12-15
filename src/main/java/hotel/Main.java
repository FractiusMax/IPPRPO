package hotel;

import ch.qos.logback.classic.Level;
import hotel.config.ApplicationConfig;
import hotel.config.ConfigLoader;
import hotel.config.ConfigurationException;
import hotel.metrics.ApplicationMetrics;
import hotel.metrics.MetricsHttpServer;
import hotel.metrics.MetricsRegistry;
import hotel.model.Guest;
import hotel.model.Room;
import hotel.repository.BookingRepository;
import hotel.repository.InMemoryBookingRepository;
import hotel.service.BookingService;
import hotel.service.ConsoleNotificationService;
import hotel.service.FailingNotificationService;
import hotel.service.NotificationService;
import hotel.util.Config;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.time.LocalDate;

/**
 * Точка входа приложения "Отель".
 *
 * <p>Режимы запуска:</p>
 * <ul>
 *     <li>без аргументов — загрузка конфигурации окружения и выполнение
 *     демонстрационного сценария с проверкой ожидаемого результата;</li>
 *     <li>{@code --check-config} — только проверка конфигурации выбранного
 *     окружения (используется на этапе проверки конфигурации в Jenkins);</li>
 *     <li>{@code --serve} — демонстрационные операции в цикле с публикацией
 *     метрик Prometheus (режим лабораторной работы № 6);</li>
 *     <li>{@code --simulate-failures} — сценарий моделирования нештатных
 *     ситуаций (ЛР №9) с публикацией метрик Prometheus.</li>
 * </ul>
 *
 * <p>Путь к файлу конфигурации передаётся системным свойством
 * {@code -Dapp.config=путь} или переменной окружения {@code APP_CONFIG=путь}.</p>
 *
 * <p>Системное свойство {@code -Dapp.notification.mode} выбирает реализацию
 * службы уведомлений: {@code normal} (по умолчанию) либо {@code failing} —
 * отказ дополнительной зависимости для моделирования сбоя.</p>
 */
public final class Main {

    private static final Logger LOG = LoggerFactory.getLogger(Main.class);

    private static final String SERVE_ARGUMENT = "--serve";

    private static final String CHECK_CONFIG_ARGUMENT = "--check-config";

    private static final String SIMULATE_FAILURES_ARGUMENT = "--simulate-failures";

    public static final String EXPECTED_ENVIRONMENT_PROPERTY = "app.expected.environment";

    /**
     * Системное свойство выбора реализации службы уведомлений:
     * {@code normal} или {@code failing}.
     */
    public static final String NOTIFICATION_MODE_PROPERTY = "app.notification.mode";

    public static final String NOTIFICATION_MODE_NORMAL = "normal";

    public static final String NOTIFICATION_MODE_FAILING = "failing";

    private static final String METRICS_PORT_KEY = "metrics.port";

    private static final String DEMO_INTERVAL_KEY = "metrics.demo.interval.seconds";

    private static final String METRICS_HOLD_KEY = "metrics.hold.seconds";

    private static final int DEFAULT_METRICS_PORT = 8081;

    private static final int DEFAULT_DEMO_INTERVAL_SECONDS = 5;

    private static final int DEFAULT_METRICS_HOLD_SECONDS = 60;

    private static final int EXIT_CODE_OK = 0;

    private static final int EXIT_CODE_CONFIG_ERROR = 2;

    private static final int EXIT_CODE_SCENARIO_FAILED = 3;

    private Main() {
    }


    public static void main(String[] args) {
        ApplicationConfig config;
        try {
            config = ConfigLoader.load();
        } catch (ConfigurationException e) {
            LOG.error("[CONFIG-ERROR] {}", e.getMessage());
            System.exit(EXIT_CODE_CONFIG_ERROR);
            return;
        }

        applyLoggingLevel(config);
        printConfiguration(config);

        String expectedEnvironment = System.getProperty(EXPECTED_ENVIRONMENT_PROPERTY);
        if (expectedEnvironment != null && !expectedEnvironment.trim().isEmpty()
                && !expectedEnvironment.trim().equalsIgnoreCase(config.getEnvironment())) {
            LOG.error("[CONFIG-ERROR] Запрошено окружение '{}', но загружено '{}'",
                    expectedEnvironment, config.getEnvironment());
            System.exit(EXIT_CODE_CONFIG_ERROR);
            return;
        }

        if (hasArgument(args, CHECK_CONFIG_ARGUMENT)) {
            LOG.info("[CONFIG-CHECK] OK: конфигурация окружения '{}' загружена и корректна",
                    config.getEnvironment());
            System.exit(EXIT_CODE_OK);
            return;
        }

        Config.print();

        ApplicationMetrics metrics = MetricsRegistry.getMetrics();
        PrometheusMeterRegistry registry = MetricsRegistry.getRegistry();
        BookingRepository repository = new InMemoryBookingRepository();
        BookingService service = new BookingService(repository, config, metrics,
                createNotificationService(System.getProperty(NOTIFICATION_MODE_PROPERTY)));

        if (hasArgument(args, SERVE_ARGUMENT)) {
            serve(service, registry);
            return;
        }

        if (hasArgument(args, SIMULATE_FAILURES_ARGUMENT)) {
            simulateFailures(service, repository, config, metrics, registry);
            return;
        }

        DemoResult result = new DemoScenario(service, config).run();
        for (String step : result.getSteps()) {
            LOG.info("[SCENARIO] {}", step);
        }
        for (String failure : result.getFailures()) {
            LOG.error("[SCENARIO-FAIL] {}", failure);
        }
        printMetrics(registry);

        if (result.isOk()) {
            LOG.info("[RESULT] OK");
            System.exit(EXIT_CODE_OK);
            return;
        }
        LOG.error("[RESULT] FAILED");
        System.exit(EXIT_CODE_SCENARIO_FAILED);
    }


    /**
     * Создаёт реализацию службы уведомлений по значению системного свойства
     * {@code app.notification.mode}.
     *
     * @param mode режим работы службы уведомлений
     * @return реализация службы уведомлений
     */
    private static NotificationService createNotificationService(String mode) {
        if (NOTIFICATION_MODE_FAILING.equalsIgnoreCase(mode == null ? "" : mode.trim())) {
            LOG.warn("Режим службы уведомлений: {} (моделирование отказа зависимости)",
                    NOTIFICATION_MODE_FAILING);
            return new FailingNotificationService();
        }
        return new ConsoleNotificationService();
    }


    /**
     * Выполняет сценарий моделирования нештатных ситуаций (ЛР №9).
     *
     * <p>После выполнения сценария HTTP-сервер метрик остаётся доступным
     * заданное время ({@code metrics.hold.seconds}, по умолчанию 60 секунд),
     * чтобы Prometheus успел собрать показатели, а Grafana — отобразить их.</p>
     *
     * @param service основной сервис бронирования
     * @param repository хранилище броней
     * @param config конфигурация окружения
     * @param metrics сборщик показателей
     * @param registry реестр метрик Prometheus
     */
    private static void simulateFailures(BookingService service, BookingRepository repository,
                                         ApplicationConfig config, ApplicationMetrics metrics,
                                         PrometheusMeterRegistry registry) {
        int port = Config.getInt(METRICS_PORT_KEY, DEFAULT_METRICS_PORT);
        int hold = Config.getInt(METRICS_HOLD_KEY, DEFAULT_METRICS_HOLD_SECONDS);

        MetricsHttpServer server = new MetricsHttpServer(registry, port);
        boolean started = false;
        try {
            server.start();
            started = true;
        } catch (IOException e) {
            LOG.error("Не удалось запустить HTTP-сервер метрик на порту {}", port, e);
        }

        BookingService serviceWithFailingNotifications = new BookingService(repository, config, metrics,
                new FailingNotificationService());
        DemoResult result = new FailureSimulationScenario(service, serviceWithFailingNotifications,
                repository, config, metrics).run();
        for (String step : result.getSteps()) {
            LOG.info("[SIMULATION] {}", step);
        }
        for (String failure : result.getFailures()) {
            LOG.error("[SIMULATION-FAIL] {}", failure);
        }
        printMetrics(registry);

        if (started) {
            LOG.info("Endpoint метрик http://localhost:{}{} доступен для сбора Prometheus ещё {} с",
                    server.getPort(), MetricsHttpServer.METRICS_PATH, hold);
            try {
                Thread.sleep(hold * 1000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            server.stop();
        }

        if (result.isOk()) {
            LOG.info("[RESULT] OK");
            System.exit(EXIT_CODE_OK);
            return;
        }
        LOG.error("[RESULT] FAILED");
        System.exit(EXIT_CODE_SCENARIO_FAILED);
    }


    private static void printConfiguration(ApplicationConfig config) {
        LOG.info("[CONFIG] app.name={}", config.getAppName());
        LOG.info("[CONFIG] environment={}", config.getEnvironment());
        LOG.info("[CONFIG] room.max.guests={}", config.getMaxGuestsPerRoom());
        LOG.info("[CONFIG] booking.min.nights={}", config.getMinNights());
        LOG.info("[CONFIG] logging.level={}", config.getLoggingLevel());
        LOG.info("[CONFIG] source={}", config.getSource());
    }


    private static void applyLoggingLevel(ApplicationConfig config) {
        Level level = Level.toLevel(config.getLoggingLevel(), Level.INFO);
        Logger root = LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        if (root instanceof ch.qos.logback.classic.Logger) {
            ((ch.qos.logback.classic.Logger) root).setLevel(level);
        }
        Logger hotelLogger = LoggerFactory.getLogger("hotel");
        if (hotelLogger instanceof ch.qos.logback.classic.Logger) {
            ((ch.qos.logback.classic.Logger) hotelLogger).setLevel(level);
        }
    }


    private static boolean hasArgument(String[] args, String argument) {
        for (String current : args) {
            if (argument.equals(current)) {
                return true;
            }
        }
        return false;
    }


    private static void serve(BookingService service, PrometheusMeterRegistry registry) {
        int port = Config.getInt(METRICS_PORT_KEY, DEFAULT_METRICS_PORT);
        int interval = Config.getInt(DEMO_INTERVAL_KEY, DEFAULT_DEMO_INTERVAL_SECONDS);

        MetricsHttpServer server = new MetricsHttpServer(registry, port);
        try {
            server.start();
        } catch (IOException e) {
            LOG.error("Не удалось запустить HTTP-сервер метрик на порту {}", port, e);
            return;
        }
        Runtime.getRuntime().addShutdownHook(new Thread(server::stop));

        LOG.info("Режим --serve: демонстрационные операции выполняются каждые {} с, "
                + "метрики доступны по адресу http://localhost:{}{}",
                interval, server.getPort(), MetricsHttpServer.METRICS_PATH);

        int cycle = 0;
        while (true) {
            cycle++;
            runDemoCycle(service, cycle);
            try {
                Thread.sleep(interval * 1000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                LOG.info("Приложение остановлено по прерыванию");
                server.stop();
                return;
            }
        }
    }


    private static void runDemoCycle(BookingService service, int cycle) {
        LocalDate checkIn = LocalDate.of(2026, 1, 1).plusDays(10L * (cycle - 1));
        LocalDate checkOut = checkIn.plusDays(5);
        Room room = new Room(101, "Стандарт");
        Room deluxe = new Room(202, "Люкс");
        Guest first = new Guest(1, "Иванов");
        Guest second = new Guest(2, "Петров");

        LOG.info("--- Демонстрационный цикл {} (заезд {}, выезд {}) ---",
                cycle, checkIn, checkOut);

        service.book(first, room, checkIn, checkOut);
        service.book(first, deluxe, checkIn, checkOut);

        try {
            service.book(second, room, checkIn.plusDays(1), checkOut.plusDays(1));
        } catch (IllegalStateException e) {
            LOG.warn("Бронирование отклонено: {}", e.getMessage());
        }

        try {
            service.book(second, room, checkOut.plusDays(1), checkOut);
        } catch (IllegalArgumentException e) {
            LOG.error("Бронирование не выполнено: {}", e.getMessage());
        }
    }


    private static void printMetrics(PrometheusMeterRegistry registry) {
        LOG.info("--- Текущие метрики приложения (формат Prometheus) ---");
        for (String line : registry.scrape().split("\n")) {
            if (line.contains("_bucket")) {
                continue;
            }
            if (line.startsWith("application_") || line.startsWith("hotel_")) {
                LOG.info("{}", line);
            }
        }
    }
}
