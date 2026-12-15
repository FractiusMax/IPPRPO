package hotel;

import hotel.config.ApplicationConfig;
import hotel.metrics.ApplicationMetrics;
import hotel.model.Booking;
import hotel.model.Guest;
import hotel.model.Room;
import hotel.repository.BookingRepository;
import hotel.service.BookingService;
import hotel.service.MinimumStayViolationException;
import hotel.service.RoomAlreadyBookedException;
import hotel.service.RoomCapacityExceededException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Сценарий моделирования нештатных ситуаций (ЛР №9, вариант 7 «Отель»).
 *
 * <p>Сценарий последовательно выполняет одну корректную операцию, пять
 * некорректных операций и одну операцию с отказом дополнительной зависимости
 * (службы уведомлений), после чего проверяет, что:</p>
 * <ul>
 *     <li>каждая некорректная операция отклонена с понятным сообщением;</li>
 *     <li>после отклонённых операций состояние хранилища не изменилось;</li>
 *     <li>отказ службы уведомлений не приводит к появлению некорректной брони;</li>
 *     <li>после ошибок приложение продолжает выполнять корректные операции.</li>
 * </ul>
 *
 * <p>Результат проверок возвращается в {@link DemoResult} тем же способом,
 * что и в демонстрационном сценарии предыдущих лабораторных работ.</p>
 */
public final class FailureSimulationScenario {

    public static final String STEP_SUCCESS_BOOKING = "success-booking";

    public static final String STEP_EMPTY_GUESTS_REJECTED = "empty-guests-rejected";

    public static final String STEP_CAPACITY_REJECTED = "capacity-rejected";

    public static final String STEP_MIN_NIGHTS_REJECTED = "min-nights-rejected";

    public static final String STEP_OCCUPIED_ROOM_REJECTED = "occupied-room-rejected";

    public static final String STEP_INVALID_DATES_REJECTED = "invalid-dates-rejected";

    public static final String STEP_NOTIFICATION_FAILURE = "notification-failure";

    public static final String STEP_STATE_UNCHANGED = "state-unchanged";

    public static final String STEP_RECOVERY = "recovery";

    private static final Logger LOG = LoggerFactory.getLogger(FailureSimulationScenario.class);

    private static final LocalDate CHECK_IN = LocalDate.of(2026, 7, 1);

    private final BookingService service;

    private final BookingService serviceWithFailingNotifications;

    private final BookingRepository repository;

    private final ApplicationConfig config;

    private final ApplicationMetrics metrics;

    /**
     * Создаёт сценарий моделирования сбоев.
     *
     * @param service основной сервис бронирования
     * @param serviceWithFailingNotifications сервис с отказом службы уведомлений
     * @param repository хранилище броней
     * @param config конфигурация окружения
     * @param metrics сборщик показателей
     */
    public FailureSimulationScenario(BookingService service,
                                     BookingService serviceWithFailingNotifications,
                                     BookingRepository repository,
                                     ApplicationConfig config,
                                     ApplicationMetrics metrics) {
        this.service = service;
        this.serviceWithFailingNotifications = serviceWithFailingNotifications;
        this.repository = repository;
        this.config = config;
        this.metrics = metrics;
    }

    /**
     * Выполняет сценарий и возвращает результат проверок.
     *
     * @return результат проверок
     */
    public DemoResult run() {
        DemoResult result = new DemoResult();
        Room room = new Room(101, "Стандарт");
        int maxGuests = config.getMaxGuestsPerRoom();
        int minNights = config.getMinNights();

        createSuccessfulBooking(result, room, minNights);
        int bookingsAfterSuccess = repository.findAll().size();

        rejectEmptyGuests(result, room, minNights);
        rejectOverCapacity(result, room, maxGuests, minNights);
        rejectShortStay(result, room, minNights);
        rejectOccupiedRoom(result, room, minNights);
        rejectInvalidDates(result, room, minNights);

        checkStateUnchanged(result, bookingsAfterSuccess);
        simulateNotificationFailure(result, minNights);
        checkRecovery(result, minNights);

        LOG.info("Сценарий моделирования сбоев завершён: проверок пройдено {}, ошибок {}",
                result.getSteps().size(), result.getFailures().size());
        return result;
    }

    private void createSuccessfulBooking(DemoResult result, Room room, int minNights) {
        try {
            Booking booking = service.book(guests(1), room, CHECK_IN, CHECK_IN.plusDays(minNights));
            result.step(STEP_SUCCESS_BOOKING, "бронь №" + booking.getId() + " создана, гостей: 1, суток: " + minNights);
        } catch (RuntimeException e) {
            result.fail(STEP_SUCCESS_BOOKING, "корректная операция не выполнена: " + e.getMessage());
        }
    }

    private void rejectEmptyGuests(DemoResult result, Room room, int minNights) {
        int before = repository.findAll().size();
        try {
            service.book(Collections.emptyList(), room,
                    CHECK_IN.plusMonths(1), CHECK_IN.plusMonths(1).plusDays(minNights));
            result.fail(STEP_EMPTY_GUESTS_REJECTED, "бронирование без гостей было выполнено");
        } catch (IllegalArgumentException e) {
            result.step(STEP_EMPTY_GUESTS_REJECTED, e.getMessage());
        } catch (RuntimeException e) {
            result.fail(STEP_EMPTY_GUESTS_REJECTED,
                    "ожидался отказ по некорректным данным, получено: " + e.getMessage());
        }
        checkBookingCount(result, STEP_EMPTY_GUESTS_REJECTED, before);
    }

    private void rejectOverCapacity(DemoResult result, Room room, int maxGuests, int minNights) {
        int before = repository.findAll().size();
        try {
            service.book(guests(maxGuests + 1), room,
                    CHECK_IN.plusMonths(2), CHECK_IN.plusMonths(2).plusDays(minNights));
            result.fail(STEP_CAPACITY_REJECTED, "бронирование на " + (maxGuests + 1)
                    + " гостей было выполнено, хотя разрешено не более " + maxGuests);
        } catch (RoomCapacityExceededException e) {
            result.step(STEP_CAPACITY_REJECTED, e.getMessage());
        } catch (RuntimeException e) {
            result.fail(STEP_CAPACITY_REJECTED, "ожидался отказ по вместимости, получено: " + e.getMessage());
        }
        checkBookingCount(result, STEP_CAPACITY_REJECTED, before);
    }

    private void rejectShortStay(DemoResult result, Room room, int minNights) {
        if (minNights < 2) {
            result.step(STEP_MIN_NIGHTS_REJECTED,
                    "проверка неприменима: минимальный срок окружения равен " + minNights + " сут.");
            return;
        }
        int before = repository.findAll().size();
        try {
            service.book(guests(1), room,
                    CHECK_IN.plusMonths(3), CHECK_IN.plusMonths(3).plusDays(minNights - 1));
            result.fail(STEP_MIN_NIGHTS_REJECTED, "бронирование на " + (minNights - 1)
                    + " сут. было выполнено, хотя минимум " + minNights + " сут.");
        } catch (MinimumStayViolationException e) {
            result.step(STEP_MIN_NIGHTS_REJECTED, e.getMessage());
        } catch (RuntimeException e) {
            result.fail(STEP_MIN_NIGHTS_REJECTED, "ожидался отказ по длительности, получено: " + e.getMessage());
        }
        checkBookingCount(result, STEP_MIN_NIGHTS_REJECTED, before);
    }

    private void rejectOccupiedRoom(DemoResult result, Room room, int minNights) {
        int before = repository.findAll().size();
        try {
            service.book(guests(1), room, CHECK_IN, CHECK_IN.plusDays(minNights));
            result.fail(STEP_OCCUPIED_ROOM_REJECTED, "повторное бронирование занятых дат было выполнено");
        } catch (RoomAlreadyBookedException e) {
            result.step(STEP_OCCUPIED_ROOM_REJECTED, e.getMessage());
        } catch (RuntimeException e) {
            result.fail(STEP_OCCUPIED_ROOM_REJECTED, "ожидался отказ по занятости номера, получено: " + e.getMessage());
        }
        checkBookingCount(result, STEP_OCCUPIED_ROOM_REJECTED, before);
    }

    private void rejectInvalidDates(DemoResult result, Room room, int minNights) {
        int before = repository.findAll().size();
        try {
            service.book(guests(1), room,
                    CHECK_IN.plusMonths(4).plusDays(minNights), CHECK_IN.plusMonths(4));
            result.fail(STEP_INVALID_DATES_REJECTED, "бронирование с выездом раньше заезда было выполнено");
        } catch (IllegalArgumentException e) {
            result.step(STEP_INVALID_DATES_REJECTED, e.getMessage());
        } catch (RuntimeException e) {
            result.fail(STEP_INVALID_DATES_REJECTED,
                    "ожидался отказ по некорректным датам, получено: " + e.getMessage());
        }
        checkBookingCount(result, STEP_INVALID_DATES_REJECTED, before);
    }

    private void checkStateUnchanged(DemoResult result, int expectedCount) {
        int actual = repository.findAll().size();
        if (actual == expectedCount) {
            result.step(STEP_STATE_UNCHANGED,
                    "после пяти отклонённых операций количество броней не изменилось: " + actual);
        } else {
            result.fail(STEP_STATE_UNCHANGED,
                    "после отклонённых операций количество броней изменилось: было "
                            + expectedCount + ", стало " + actual);
        }
    }

    private void simulateNotificationFailure(DemoResult result, int minNights) {
        Room room = new Room(202, "Люкс");
        double failuresBefore = metrics.notificationsFailures().count();
        try {
            Booking booking = serviceWithFailingNotifications.book(guests(1), room,
                    CHECK_IN.plusMonths(5), CHECK_IN.plusMonths(5).plusDays(minNights));
            boolean saved = repository.findAll().stream()
                    .anyMatch(item -> item.getId() == booking.getId());
            double failuresAfter = metrics.notificationsFailures().count();
            if (saved) {
                result.step(STEP_NOTIFICATION_FAILURE,
                        "уведомление не отправлено, но бронь №" + booking.getId()
                                + " создана и сохранена корректно (неудачных уведомлений: "
                                + failuresBefore + " -> " + failuresAfter + ")");
            } else {
                result.fail(STEP_NOTIFICATION_FAILURE,
                        "бронь №" + booking.getId() + " не сохранена после отказа службы уведомлений");
            }
        } catch (RuntimeException e) {
            result.fail(STEP_NOTIFICATION_FAILURE,
                    "отказ службы уведомлений не должен отменять бронирование, получено: " + e.getMessage());
        }
    }

    private void checkRecovery(DemoResult result, int minNights) {
        Room room = new Room(303, "Стандарт");
        try {
            Booking booking = service.book(guests(1), room,
                    CHECK_IN.plusMonths(6), CHECK_IN.plusMonths(6).plusDays(minNights));
            result.step(STEP_RECOVERY, "после смоделированных ошибок выполнена корректная операция, бронь №"
                    + booking.getId());
        } catch (RuntimeException e) {
            result.fail(STEP_RECOVERY, "после ошибок корректная операция не выполнена: " + e.getMessage());
        }
    }

    private void checkBookingCount(DemoResult result, String step, int before) {
        int after = repository.findAll().size();
        if (after != before) {
            result.fail(step, "отклонённая операция изменила состояние: было " + before + " броней, стало " + after);
        }
    }

    private List<Guest> guests(int count) {
        List<Guest> result = new ArrayList<>();
        for (int index = 1; index <= count; index++) {
            result.add(new Guest(index, "Гость-" + index));
        }
        return result;
    }
}
