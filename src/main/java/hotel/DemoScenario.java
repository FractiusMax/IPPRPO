package hotel;

import hotel.config.ApplicationConfig;
import hotel.config.SecretProvider;
import hotel.model.Booking;
import hotel.model.Guest;
import hotel.model.Room;
import hotel.service.AdminAuthorizationException;
import hotel.service.BookingService;
import hotel.service.MinimumStayViolationException;
import hotel.service.RoomCapacityExceededException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Демонстрационный сценарий работы приложения в выбранном окружении.
 *
 * <p>Сценарий показывает, что параметры конфигурации действительно влияют на
 * поведение приложения:</p>
 * <ul>
 *     <li>бронь создаётся на предельных значениях окружения;</li>
 *     <li>бронирование сверх вместимости номера отклоняется;</li>
 *     <li>бронирование короче минимального срока отклоняется;</li>
 *     <li>административная отмена выполняется только при верном секрете.</li>
 * </ul>
 *
 * <p>Сценарий сам проверяет ожидаемый результат и возвращает его в
 * {@link DemoResult}: это позволяет использовать его как дымовую проверку
 * (smoke test) на этапе развертывания.</p>
 */
public final class DemoScenario {

    public static final String STEP_BOOKING_CREATED = "booking-created";

    public static final String STEP_CAPACITY_REJECTED = "capacity-rejected";

    public static final String STEP_MIN_NIGHTS_REJECTED = "min-nights-rejected";

    public static final String STEP_ADMIN_CANCEL_AUTHORIZED = "admin-cancel-authorized";

    public static final String STEP_ADMIN_CANCEL_DENIED = "admin-cancel-denied";

    private static final Logger LOG = LoggerFactory.getLogger(DemoScenario.class);

    private static final LocalDate CHECK_IN = LocalDate.of(2026, 6, 1);

    private final BookingService service;

    private final ApplicationConfig config;

    public DemoScenario(BookingService service, ApplicationConfig config) {
        this.service = service;
        this.config = config;
    }

    /**
     * Выполняет демонстрационный сценарий и возвращает результат проверок.
     *
     * @return результат сценария
     */
    public DemoResult run() {
        DemoResult result = new DemoResult();
        Room room = new Room(101, "Стандарт");
        int maxGuests = config.getMaxGuestsPerRoom();
        int minNights = config.getMinNights();

        createBookingAtLimit(result, room, maxGuests, minNights);
        checkCapacityLimit(result, room, maxGuests, minNights);
        checkMinimumStay(result, room, maxGuests, minNights);
        checkAdministrativeCancellation(result, room, maxGuests, minNights);

        LOG.info("Демонстрационный сценарий окружения '{}' завершён: проверок пройдено {}, ошибок {}",
                config.getEnvironment(), result.getSteps().size(), result.getFailures().size());
        return result;
    }

    private void createBookingAtLimit(DemoResult result, Room room, int maxGuests, int minNights) {
        LocalDate checkIn = CHECK_IN;
        LocalDate checkOut = checkIn.plusDays(minNights);
        try {
            Booking booking = service.book(guests(maxGuests), room, checkIn, checkOut);
            result.step(STEP_BOOKING_CREATED, "бронь №" + booking.getId() + ", гостей: " + maxGuests
                    + ", суток: " + minNights + " (окружение '" + config.getEnvironment() + "')");
        } catch (RuntimeException e) {
            result.fail(STEP_BOOKING_CREATED,
                    "бронирование на допустимых значениях окружения не выполнено: " + e.getMessage());
        }
    }

    private void checkCapacityLimit(DemoResult result, Room room, int maxGuests, int minNights) {
        LocalDate checkIn = CHECK_IN.plusMonths(1);
        LocalDate checkOut = checkIn.plusDays(minNights);
        try {
            service.book(guests(maxGuests + 1), room, checkIn, checkOut);
            result.fail(STEP_CAPACITY_REJECTED,
                    "бронирование на " + (maxGuests + 1) + " гостей было создано, хотя в окружении '"
                            + config.getEnvironment() + "' разрешено не более " + maxGuests);
        } catch (RoomCapacityExceededException e) {
            result.step(STEP_CAPACITY_REJECTED, e.getMessage());
        } catch (RuntimeException e) {
            result.fail(STEP_CAPACITY_REJECTED, "ожидался отказ по вместимости, получено: " + e.getMessage());
        }
    }

    private void checkMinimumStay(DemoResult result, Room room, int maxGuests, int minNights) {
        if (minNights < 2) {
            result.step(STEP_MIN_NIGHTS_REJECTED,
                    "проверка неприменима: минимальный срок окружения равен " + minNights + " сут.");
            return;
        }
        LocalDate checkIn = CHECK_IN.plusMonths(2);
        LocalDate checkOut = checkIn.plusDays(minNights - 1);
        try {
            service.book(guests(1), room, checkIn, checkOut);
            result.fail(STEP_MIN_NIGHTS_REJECTED,
                    "бронирование на " + (minNights - 1) + " сут. было создано, хотя в окружении '"
                            + config.getEnvironment() + "' минимум " + minNights + " сут.");
        } catch (MinimumStayViolationException e) {
            result.step(STEP_MIN_NIGHTS_REJECTED, e.getMessage());
        } catch (RuntimeException e) {
            result.fail(STEP_MIN_NIGHTS_REJECTED, "ожидался отказ по длительности, получено: " + e.getMessage());
        }
    }

    private void checkAdministrativeCancellation(DemoResult result, Room room, int maxGuests, int minNights) {
        LocalDate checkIn = CHECK_IN.plusMonths(3);
        LocalDate checkOut = checkIn.plusDays(minNights);
        Booking booking;
        try {
            booking = service.book(guests(1), room, checkIn, checkOut);
        } catch (RuntimeException e) {
            result.fail(STEP_ADMIN_CANCEL_AUTHORIZED,
                    "не удалось создать бронь для проверки отмены: " + e.getMessage());
            return;
        }

        Optional<String> token = SecretProvider.findAdminToken();
        if (token.isEmpty()) {
            result.step(STEP_ADMIN_CANCEL_AUTHORIZED,
                    "проверка не выполнена: секрет не передан (переменная окружения "
                            + SecretProvider.ADMIN_TOKEN_ENV + " не задана)");
            return;
        }

        try {
            service.cancelByAdmin(booking, token.get());
            result.step(STEP_ADMIN_CANCEL_AUTHORIZED, "бронь №" + booking.getId()
                    + " отменена администратором, секрет принят");
        } catch (AdminAuthorizationException e) {
            result.fail(STEP_ADMIN_CANCEL_AUTHORIZED, "верный секрет не позволил отменить бронь: " + e.getMessage());
        }

        try {
            service.cancelByAdmin(booking, "wrong-test-token");
            result.fail(STEP_ADMIN_CANCEL_DENIED, "операция с неверным секретом была выполнена");
        } catch (AdminAuthorizationException e) {
            result.step(STEP_ADMIN_CANCEL_DENIED, e.getMessage());
        }
    }

    private List<Guest> guests(int count) {
        List<Guest> guests = new ArrayList<>();
        for (int index = 1; index <= count; index++) {
            guests.add(new Guest(index, "Гость-" + index));
        }
        return guests;
    }
}
