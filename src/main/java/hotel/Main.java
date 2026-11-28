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
 *     метрик Prometheus (режим лабораторной работы № 6).</li>
 * </ul>
 *
 * <p>Путь к файлу конфигурации передаётся системным свойством
 * {@code -Dapp.config=путь} или переменной окружения {@code APP_CONFIG=путь}.</p>
 */
public final class Main {

    private static final Logger LOG = LoggerFactory.getLogger(Main.class);

    private static final String SERVE_ARGUMENT = "--serve";

    private static final String CHECK_CONFIG_ARGUMENT = "--check-config";

    public static final String EXPECTED_ENVIRONMENT_PROPERTY = "app.expected.environment";

    private static final String METRICS_PORT_KEY = "metrics.port";

    private static final String DEMO_INTERVAL_KEY = "metrics.demo.interval.seconds";

    private static final int DEFAULT_METRICS_PORT = 8081;

    private static final int DEFAULT_DEMO_INTERVAL_SECONDS = 5;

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

        // Временная правка для лабораторной работы № 8: версия, которая
        // проходит проверку конфигурации, но не проходит проверку запуска.
        if (!hasArgument(args, CHECK_CONFIG_ARGUMENT)) {
            LOG.error("[RESULT] FAILED: сломанная версия приложения (проверка отката)");
            System.exit(9);
        }

        Config.print();

        ApplicationMetrics metrics = MetricsRegistry.getMetrics();
        PrometheusMeterRegistry registry = MetricsRegistry.getRegistry();
        BookingRepository repository = new InMemoryBookingRepository();
        BookingService service = new BookingService(repository, config, metrics);

        if (hasArgument(args, SERVE_ARGUMENT)) {
            serve(service, registry);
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
