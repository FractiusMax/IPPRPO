package hotel.reliability;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import hotel.TestConfigs;
import hotel.config.ConfigLoader;
import hotel.config.ConfigurationException;
import hotel.metrics.ApplicationMetrics;
import hotel.model.Booking;
import hotel.model.Guest;
import hotel.model.Room;
import hotel.repository.InMemoryBookingRepository;
import hotel.service.BookingService;
import hotel.service.FailingNotificationService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ЛР №9: моделирование сбоев и проверка реакции приложения
 * (вариант 7 «Отель»).
 *
 * <p>Проверяются три контролируемые нештатные ситуации:</p>
 * <ol>
 *     <li>отказ дополнительной операции отправки уведомления;</li>
 *     <li>ошибка конфигурации окружения;</li>
 *     <li>некорректные входные данные: приложение не должно аварийно
 *     завершаться и обязано продолжить работу.</li>
 * </ol>
 */
class FailureSimulationTest {

    private static final LocalDate CHECK_IN = LocalDate.of(2026, 10, 1);

    private static final String LOGGER_NAME = "hotel.service.BookingService";

    private static final String VALID_TOKEN_SHA256 =
            "d004b4a1ed33f9a3c9306c686938092d62165837e2120cbafa172c9fe8d6a44a";

    private InMemoryBookingRepository repository;

    private ApplicationMetrics metrics;

    private BookingService service;

    private Room room;

    private ch.qos.logback.classic.Logger serviceLogger;

    private ListAppender<ILoggingEvent> appender;

    @BeforeEach
    void setUp() {
        repository = new InMemoryBookingRepository();
        metrics = new ApplicationMetrics(new SimpleMeterRegistry());
        service = new BookingService(repository, TestConfigs.dev(), metrics);
        room = new Room(101, "Стандарт");

        LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
        serviceLogger = context.getLogger(LOGGER_NAME);
        appender = new ListAppender<>();
        appender.start();
        serviceLogger.addAppender(appender);
    }

    @Test
    @DisplayName("Отказ службы уведомлений не приводит к появлению некорректного бронирования")
    void notificationFailureDoesNotCancelBooking() {
        BookingService failingService = new BookingService(repository, TestConfigs.dev(), metrics,
                new FailingNotificationService());

        Booking booking = failingService.book(new Guest(1, "Иванов"), room, CHECK_IN, CHECK_IN.plusDays(3));

        assertNotNull(booking, "Бронь должна быть создана: отказ уведомления не критичен");
        assertFalse(booking.isCancelled());
        assertEquals(1, repository.findAll().size());
        assertEquals(booking.getId(), repository.findAll().get(0).getId());
        assertEquals(booking.getCheckOut(), repository.findAll().get(0).getCheckOut());
    }

    @Test
    @DisplayName("Отказ службы уведомлений учитывается в метриках отдельно от ошибок операции")
    void notificationFailureIsRegisteredInMetrics() {
        BookingService failingService = new BookingService(repository, TestConfigs.dev(), metrics,
                new FailingNotificationService());

        failingService.book(new Guest(1, "Иванов"), room, CHECK_IN, CHECK_IN.plusDays(3));

        assertEquals(1.0, metrics.notificationsFailures().count(), 0.0001);
        assertEquals(1.0, metrics.operationsWithResult(ApplicationMetrics.RESULT_SUCCESS).count(), 0.0001);
        assertEquals(0.0, metrics.operationsWithResult(ApplicationMetrics.RESULT_ERROR).count(), 0.0001);
    }

    @Test
    @DisplayName("Отказ службы уведомлений регистрируется в журнале уровнем ERROR")
    void notificationFailureIsLoggedWithErrorLevel() {
        BookingService failingService = new BookingService(repository, TestConfigs.dev(), metrics,
                new FailingNotificationService());

        failingService.book(new Guest(1, "Иванов"), room, CHECK_IN, CHECK_IN.plusDays(3));

        boolean errorFound = false;
        for (ILoggingEvent event : appender.list) {
            if (Level.ERROR.equals(event.getLevel())
                    && event.getFormattedMessage().contains("Уведомление о бронировании")) {
                errorFound = true;
            }
        }
        assertTrue(errorFound, "В журнале нет записи об отказе уведомления уровнем ERROR");
    }

    @Test
    @DisplayName("После отказа зависимости приложение продолжает выполнять корректные операции")
    void applicationRecoversAfterDependencyFailure() {
        BookingService failingService = new BookingService(repository, TestConfigs.dev(), metrics,
                new FailingNotificationService());

        failingService.book(new Guest(1, "Иванов"), room, CHECK_IN, CHECK_IN.plusDays(3));

        Booking next = service.book(new Guest(2, "Петров"), new Room(202, "Люкс"),
                CHECK_IN.plusMonths(1), CHECK_IN.plusMonths(1).plusDays(3));

        assertNotNull(next);
        assertEquals(2, repository.findAll().size());
    }

    @Test
    @DisplayName("Ошибка конфигурации: отсутствующий обязательный параметр обнаруживается")
    void configurationErrorWithMissingParameterIsDetected() throws IOException {
        Path config = Files.createTempFile("lr9-broken-", ".properties");
        Files.write(config, ("app.name=HotelSystem\n"
                + "app.environment=dev\n"
                + "booking.min.nights=2\n"
                + "admin.token.sha256=" + VALID_TOKEN_SHA256 + "\n")
                .getBytes(StandardCharsets.UTF_8));

        ConfigurationException exception =
                assertThrows(ConfigurationException.class, () -> ConfigLoader.load(config));

        assertEquals("room.max.guests", exception.getParameter());
        assertTrue(exception.getMessage().contains("room.max.guests"));
        Files.deleteIfExists(config);
    }

    @Test
    @DisplayName("Ошибка конфигурации: недопустимое значение параметра обнаруживается")
    void configurationErrorWithInvalidValueIsDetected() throws IOException {
        Path config = Files.createTempFile("lr9-invalid-", ".properties");
        Files.write(config, ("app.name=HotelSystem\n"
                + "app.environment=dev\n"
                + "room.max.guests=not-a-number\n"
                + "booking.min.nights=2\n"
                + "admin.token.sha256=" + VALID_TOKEN_SHA256 + "\n")
                .getBytes(StandardCharsets.UTF_8));

        ConfigurationException exception =
                assertThrows(ConfigurationException.class, () -> ConfigLoader.load(config));

        assertEquals("room.max.guests", exception.getParameter());
        Files.deleteIfExists(config);
    }

    @Test
    @DisplayName("Некорректные данные не приводят к аварийному завершению приложения")
    void invalidDataDoesNotCrashApplication() {
        List<RuntimeException> caught = new ArrayList<>();

        try {
            service.book(-2, room, CHECK_IN, CHECK_IN.plusDays(3));
        } catch (RuntimeException e) {
            caught.add(e);
        }

        assertEquals(1, caught.size());
        assertTrue(caught.get(0) instanceof IllegalArgumentException);
        assertTrue(repository.findAll().isEmpty());

        Booking booking = service.book(1, new Room(202, "Люкс"), CHECK_IN, CHECK_IN.plusDays(3));
        assertNotNull(booking);
    }

    @Test
    @DisplayName("Экспозиция Prometheus содержит показатели надёжности")
    void prometheusExpositionContainsReliabilityMetrics() {
        PrometheusMeterRegistry registry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
        ApplicationMetrics registryMetrics = new ApplicationMetrics(registry);
        BookingService registryService = new BookingService(repository, TestConfigs.dev(), registryMetrics);
        registryService.book(new Guest(1, "Иванов"), room, CHECK_IN, CHECK_IN.plusDays(3));

        String exposition = registry.scrape();

        assertTrue(exposition.contains("application_operations_total{result=\"success\"}"),
                "В экспозиции нет метрики application_operations_total{result=\"success\"}");
        assertTrue(exposition.contains("application_errors_total"),
                "В экспозиции нет метрики application_errors_total");
    }
}
