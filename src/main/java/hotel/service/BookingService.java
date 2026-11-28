package hotel.service;

import hotel.config.ApplicationConfig;
import hotel.config.SecretHasher;
import hotel.metrics.ApplicationMetrics;
import hotel.metrics.MetricsRegistry;
import hotel.model.Booking;
import hotel.model.Guest;
import hotel.model.Room;
import hotel.repository.BookingRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Сервис бронирования номеров.
 *
 * <p>Ограничения окружения (максимальное количество гостей в номере и
 * минимальная продолжительность проживания) передаются через конструктор в
 * виде готового объекта {@link ApplicationConfig}. Сервис не читает файлы
 * конфигурации сам и не создаёт новый объект конфигурации в методах.</p>
 */
public class BookingService {

    private static final Logger LOG = LoggerFactory.getLogger(BookingService.class);

    private final BookingRepository repository;

    private final ApplicationMetrics metrics;

    private final ApplicationConfig config;

    public BookingService(BookingRepository repository, ApplicationConfig config) {
        this(repository, config, MetricsRegistry.getMetrics());
    }

    public BookingService(BookingRepository repository, ApplicationConfig config, ApplicationMetrics metrics) {
        this.repository = repository;
        this.config = config;
        this.metrics = metrics;
    }

    /**
     * Возвращает конфигурацию окружения, с которой работает сервис.
     *
     * @return конфигурация окружения
     */
    public ApplicationConfig getConfig() {
        return config;
    }

    /**
     * Создаёт бронирование для одного гостя.
     *
     * @param guest гость
     * @param room номер
     * @param checkIn дата заезда
     * @param checkOut дата выезда
     * @return созданная бронь
     */
    public Booking book(Guest guest, Room room, LocalDate checkIn, LocalDate checkOut) {
        return book(Collections.singletonList(guest), room, checkIn, checkOut);
    }

    /**
     * Создаёт бронирование для группы гостей.
     *
     * @param guests гости, заселяющиеся в номер
     * @param room номер
     * @param checkIn дата заезда
     * @param checkOut дата выезда
     * @return созданная бронь
     * @throws RoomCapacityExceededException если гостей больше, чем разрешено конфигурацией
     * @throws MinimumStayViolationException если срок проживания меньше минимального
     * @throws RoomAlreadyBookedException если номер занят на запрошенные даты
     */
    public Booking book(List<Guest> guests, Room room, LocalDate checkIn, LocalDate checkOut) {
        LOG.info("Запрос на бронирование получен: гости={}, номер={}, заезд={}, выезд={}",
                guestNames(guests), room, checkIn, checkOut);

        metrics.recordOperation();
        long startedAt = System.nanoTime();
        try {
            validateRequest(guests, room, checkIn, checkOut);
            validateCapacity(guests);
            validateMinimumStay(checkIn, checkOut);

            if (isRoomOccupied(room, checkIn, checkOut)) {
                LOG.warn("Номер {} уже забронирован на запрошенные даты {} - {}",
                        room.getNumber(), checkIn, checkOut);
                throw new RoomAlreadyBookedException(
                        "Номер " + room.getNumber() + " уже забронирован на эти даты");
            }

            Booking booking = createBooking(guests, room, checkIn, checkOut);
            metrics.recordSuccess();
            metrics.recordBooking(room.getType());
            LOG.info("Бронь создана: {}", booking);
            return booking;
        } catch (RoomAlreadyBookedException e) {
            metrics.recordError();
            metrics.recordBookingConflict();
            throw e;
        } catch (BookingRuleException e) {
            metrics.recordError();
            metrics.recordBookingError();
            LOG.warn("Бронирование отклонено по правилам окружения '{}': {}",
                    config.getEnvironment(), e.getMessage());
            throw e;
        } catch (IllegalArgumentException e) {
            metrics.recordError();
            metrics.recordBookingError();
            throw e;
        } catch (RuntimeException e) {
            LOG.error("Ошибка выполнения операции бронирования: гости={}, номер={}",
                    guestNames(guests), room, e);
            metrics.recordError();
            metrics.recordBookingError();
            throw e;
        } finally {
            metrics.recordDuration(Duration.ofNanos(System.nanoTime() - startedAt));
        }
    }

    /**
     * Отменяет бронирование по решению администратора.
     *
     * <p>Операция доступна только при предъявлении секрета, значение которого
     * совпадает с отпечатком {@code admin.token.sha256} из конфигурации
     * окружения. Сам секрет не попадает в журнал.</p>
     *
     * @param booking бронь, которую нужно отменить
     * @param presentedToken предъявленный секрет
     * @return отменённая бронь
     * @throws AdminAuthorizationException если секрет не передан или не совпадает
     */
    public Booking cancelByAdmin(Booking booking, String presentedToken) {
        if (booking == null) {
            throw new IllegalArgumentException("Бронь не указана");
        }
        if (!isAdminTokenValid(presentedToken)) {
            LOG.warn("Административная отмена брони {} отклонена: секрет не передан или не совпадает", booking.getId());
            throw new AdminAuthorizationException(
                    "Административная отмена запрещена: секрет не передан или не совпадает с ожидаемым");
        }

        booking.cancel("административная отмена");
        metrics.recordAdminCancellation();
        LOG.info("Бронь {} отменена администратором", booking.getId());
        return booking;
    }

    private boolean isAdminTokenValid(String presentedToken) {
        if (presentedToken == null || presentedToken.trim().isEmpty()) {
            return false;
        }
        String expected = config.getAdminTokenSha256();
        if (expected == null || expected.isEmpty()) {
            return false;
        }
        return SecretHasher.sha256Hex(presentedToken.trim()).equalsIgnoreCase(expected);
    }

    private Booking createBooking(List<Guest> guests, Room room, LocalDate checkIn, LocalDate checkOut) {
        int id = repository.findAll().size() + 1;
        Booking booking = new Booking(id, guests, room, checkIn, checkOut);
        repository.save(booking);
        return booking;
    }

    private void validateRequest(List<Guest> guests, Room room, LocalDate checkIn, LocalDate checkOut) {
        if (guests == null || guests.isEmpty() || room == null) {
            LOG.error("Некорректный запрос на бронирование: не указаны гости или номер");
            throw new IllegalArgumentException("Гости и номер должны быть указаны");
        }
        if (checkIn == null || checkOut == null) {
            LOG.error("Некорректный запрос на бронирование: не указана дата заезда или выезда");
            throw new IllegalArgumentException("Даты заезда и выезда должны быть указаны");
        }
        if (!checkOut.isAfter(checkIn)) {
            LOG.error("Некорректный запрос на бронирование: дата выезда {} раньше даты заезда {}",
                    checkOut, checkIn);
            throw new IllegalArgumentException("Дата выезда должна быть позже даты заезда");
        }
    }

    private void validateCapacity(List<Guest> guests) {
        int limit = config.getMaxGuestsPerRoom();
        if (guests.size() > limit) {
            throw new RoomCapacityExceededException("В номере не может проживать больше " + limit
                    + " гостей, запрошено: " + guests.size() + " (room.max.guests окружения '"
                    + config.getEnvironment() + "')");
        }
    }

    private void validateMinimumStay(LocalDate checkIn, LocalDate checkOut) {
        long nights = ChronoUnit.DAYS.between(checkIn, checkOut);
        int minimum = config.getMinNights();
        if (nights < minimum) {
            throw new MinimumStayViolationException("Минимальная продолжительность проживания в окружении '"
                    + config.getEnvironment() + "' составляет " + minimum + " сут. (booking.min.nights), запрошено: "
                    + nights);
        }
    }

    private boolean isRoomOccupied(Room room, LocalDate checkIn, LocalDate checkOut) {
        List<Booking> existing = repository.findByRoom(room.getNumber());
        for (Booking booking : existing) {
            if (booking.overlapsWith(checkIn, checkOut)) {
                return true;
            }
        }
        return false;
    }

    private String guestNames(List<Guest> guests) {
        if (guests == null) {
            return "[]";
        }
        return guests.stream().map(Guest::getName).collect(Collectors.joining(", ", "[", "]"));
    }
}
