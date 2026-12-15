package hotel.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * Регистрация показателей надёжности приложения.
 *
 * <p>ЛР №9 расширила набор метрик. Результат каждой операции бронирования
 * фиксируется одним счётчиком {@code application.operations} с меткой
 * {@code result}, поэтому в экспозиции Prometheus появляются серии
 * {@code application_operations_total{result="success"}} и
 * {@code application_operations_total{result="error"}}. Общее количество
 * операций получается суммированием обеих серий.</p>
 *
 * <p>Отдельно ведётся счётчик обнаруженных ошибок
 * ({@code application_errors_total}) и счётчики отправки уведомлений, в том
 * числе неуспешных ({@code hotel_notifications_failure_total}): по ним видно,
 * что отказ дополнительной зависимости не отменяет основную операцию
 * бронирования.</p>
 */
public final class ApplicationMetrics {

    /**
     * Счётчик операций с меткой результата: {@code success} или {@code error}.
     * В экспозиции Prometheus — {@code application_operations_total}.
     */
    public static final String OPERATIONS = "application.operations";

    /**
     * Счётчик начатых операций. В экспозиции Prometheus —
     * {@code application_operations_attempts_total}.
     */
    public static final String OPERATIONS_ATTEMPTS = "application.operations.attempts";

    /**
     * Счётчик обнаруженных ошибок. В экспозиции Prometheus —
     * {@code application_errors_total}.
     */
    public static final String ERRORS = "application.errors";

    public static final String OPERATIONS_DURATION = "application.operations.duration";

    public static final String BOOKINGS = "hotel.bookings";

    public static final String BOOKINGS_CONFLICT = "hotel.bookings.conflict";

    public static final String BOOKINGS_ERROR = "hotel.bookings.error";

    public static final String BOOKINGS_BY_ROOM_TYPE = "hotel.bookings.by.room.type";

    public static final String ADMIN_CANCELLATIONS = "hotel.admin.cancellations";

    public static final String NOTIFICATIONS = "hotel.notifications";

    public static final String NOTIFICATIONS_FAILURE = "hotel.notifications.failure";

    public static final String TAG_ROOM_TYPE = "room_type";

    /**
     * Метка результата операции: {@code success} либо {@code error}.
     */
    public static final String TAG_RESULT = "result";

    public static final String RESULT_SUCCESS = "success";

    public static final String RESULT_ERROR = "error";

    private final MeterRegistry registry;

    private final Counter operationsSuccess;

    private final Counter operationsError;

    private final Counter operationsAttempts;

    private final Counter errors;

    private final Timer operationsDuration;

    private final Counter bookings;

    private final Counter bookingsConflict;

    private final Counter bookingsError;

    private final Counter adminCancellations;

    private final Counter notifications;

    private final Counter notificationsFailure;

    public ApplicationMetrics(MeterRegistry registry) {
        this.registry = registry;
        this.operationsSuccess = Counter.builder(OPERATIONS)
                .tag(TAG_RESULT, RESULT_SUCCESS)
                .description("Количество успешных операций бронирования")
                .register(registry);
        this.operationsError = Counter.builder(OPERATIONS)
                .tag(TAG_RESULT, RESULT_ERROR)
                .description("Количество неуспешных операций бронирования")
                .register(registry);
        this.operationsAttempts = Counter.builder(OPERATIONS_ATTEMPTS)
                .description("Количество начатых операций бронирования")
                .register(registry);
        this.errors = Counter.builder(ERRORS)
                .description("Общее количество ошибок, обнаруженных приложением")
                .register(registry);
        this.operationsDuration = Timer.builder(OPERATIONS_DURATION)
                .description("Длительность выполнения операции бронирования")
                .publishPercentileHistogram()
                .register(registry);
        this.bookings = Counter.builder(BOOKINGS)
                .description("Количество выполненных бронирований номеров")
                .register(registry);
        this.bookingsConflict = Counter.builder(BOOKINGS_CONFLICT)
                .description("Попытки забронировать уже занятый номер")
                .register(registry);
        this.bookingsError = Counter.builder(BOOKINGS_ERROR)
                .description("Ошибки выполнения операции бронирования")
                .register(registry);
        this.adminCancellations = Counter.builder(ADMIN_CANCELLATIONS)
                .description("Количество административных отмен бронирования")
                .register(registry);
        this.notifications = Counter.builder(NOTIFICATIONS)
                .description("Количество отправленных уведомлений о бронировании")
                .register(registry);
        this.notificationsFailure = Counter.builder(NOTIFICATIONS_FAILURE)
                .description("Количество неуспешных отправок уведомлений")
                .register(registry);
    }


    public MeterRegistry getRegistry() {
        return registry;
    }


    /**
     * Учитывает начало операции бронирования.
     */
    public void recordOperation() {
        operationsAttempts.increment();
    }


    /**
     * Фиксирует успешное завершение операции.
     */
    public void recordSuccess() {
        operationsWithResult(RESULT_SUCCESS).increment();
    }


    /**
     * Фиксирует неуспешное завершение операции и увеличивает общий счётчик
     * обнаруженных ошибок.
     */
    public void recordError() {
        operationsWithResult(RESULT_ERROR).increment();
        errors.increment();
    }


    public void recordDuration(Duration duration) {
        operationsDuration.record(duration.toMillis(), TimeUnit.MILLISECONDS);
    }


    public void recordBooking(String roomType) {
        bookings.increment();
        Counter.builder(BOOKINGS_BY_ROOM_TYPE)
                .tag(TAG_ROOM_TYPE, roomType)
                .description("Количество бронирований по типу номера")
                .register(registry)
                .increment();
    }


    public void recordBookingConflict() {
        bookingsConflict.increment();
    }


    public void recordBookingError() {
        bookingsError.increment();
    }


    public void recordAdminCancellation() {
        adminCancellations.increment();
    }


    /**
     * Фиксирует успешно отправленное уведомление о бронировании.
     */
    public void recordNotificationSent() {
        notifications.increment();
    }


    /**
     * Фиксирует неуспешную отправку уведомления: дополнительная операция
     * не удалась, но основное бронирование осталось корректным.
     */
    public void recordNotificationFailure() {
        notificationsFailure.increment();
    }


    /**
     * Возвращает счётчик неуспешных отправок уведомлений.
     *
     * @return счётчик неуспешных уведомлений
     */
    public Counter notificationsFailures() {
        return notificationsFailure;
    }


    /**
     * Возвращает счётчик операций с указанной меткой результата.
     *
     * <p>Оба счётчика регистрируются при создании {@link ApplicationMetrics},
     * поэтому серии {@code application_operations_total{result="success"}} и
     * {@code application_operations_total{result="error"}} присутствуют в
     * экспозиции Prometheus с момента запуска приложения.</p>
     *
     * @param result значение метки {@code result}
     * @return счётчик операций
     */
    public Counter operationsWithResult(String result) {
        if (RESULT_ERROR.equals(result)) {
            return operationsError;
        }
        return operationsSuccess;
    }
}
