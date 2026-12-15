package hotel.reliability;

import hotel.TestConfigs;
import hotel.model.Booking;
import hotel.model.Guest;
import hotel.model.Room;
import hotel.repository.InMemoryBookingRepository;
import hotel.service.BookingService;
import hotel.service.MinimumStayViolationException;
import hotel.service.RoomAlreadyBookedException;
import hotel.service.RoomCapacityExceededException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ЛР №9: негативное тестирование и проверка граничных значений сервиса
 * бронирования номеров (вариант 7 «Отель»).
 *
 * <p>Проверяются реальные правила бизнес-логики:</p>
 * <ul>
 *     <li>недопустимые входные данные (отрицательное и нулевое количество гостей,
 *     некорректные даты);</li>
 *     <li>превышение ограничения окружения {@code room.max.guests};</li>
 *     <li>операция при отсутствии доступного ресурса (номер занят);</li>
 *     <li>нарушение минимальной продолжительности проживания;</li>
 *     <li>граничные значения количества гостей и срока проживания;</li>
 *     <li>неизменность состояния приложения после отклонённой операции;</li>
 *     <li>продолжение работы после отклонённых операций.</li>
 * </ul>
 */
class BookingReliabilityTest {

    private static final LocalDate CHECK_IN = LocalDate.of(2026, 8, 1);

    private InMemoryBookingRepository repository;

    private BookingService service;

    private Room room;

    @BeforeEach
    void setUp() {
        repository = new InMemoryBookingRepository();
        service = new BookingService(repository, TestConfigs.dev());
        room = new Room(101, "Стандарт");
    }

    @Test
    @DisplayName("Негативный тест: отрицательное количество гостей отклоняется")
    void negativeGuestCountIsRejected() {
        int stateBefore = repository.findAll().size();

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> service.book(-1, room, CHECK_IN, CHECK_IN.plusDays(2)));

        assertTrue(exception.getMessage().contains("положительным"));
        assertEquals(stateBefore, repository.findAll().size(), "Состояние не должно изменяться при отказе");
    }

    @Test
    @DisplayName("Негативный тест: нулевое количество гостей отклоняется")
    void zeroGuestCountIsRejected() {
        int stateBefore = repository.findAll().size();

        assertThrows(IllegalArgumentException.class,
                () -> service.book(0, room, CHECK_IN, CHECK_IN.plusDays(2)));

        assertEquals(stateBefore, repository.findAll().size(), "Состояние не должно изменяться при отказе");
    }

    @Test
    @DisplayName("Негативный тест: превышение лимита room.max.guests отклоняется")
    void guestCountOverConfiguredLimitIsRejected() {
        int limit = TestConfigs.dev().getMaxGuestsPerRoom();
        int stateBefore = repository.findAll().size();

        RoomCapacityExceededException exception = assertThrows(RoomCapacityExceededException.class,
                () -> service.book(limit + 1, room, CHECK_IN, CHECK_IN.plusDays(2)));

        assertTrue(exception.getMessage().contains("room.max.guests"));
        assertEquals(stateBefore, repository.findAll().size(), "Состояние не должно изменяться при отказе");
    }

    @Test
    @DisplayName("Негативный тест: бронирование занятого номера отклоняется")
    void bookingOccupiedRoomIsRejected() {
        service.book(1, room, CHECK_IN, CHECK_IN.plusDays(3));
        int stateBefore = repository.findAll().size();

        RoomAlreadyBookedException exception = assertThrows(RoomAlreadyBookedException.class,
                () -> service.book(1, room, CHECK_IN.plusDays(1), CHECK_IN.plusDays(4)));

        assertTrue(exception.getMessage().contains("уже забронирован"));
        assertEquals(stateBefore, repository.findAll().size(), "Состояние не должно изменяться при отказе");
    }

    @Test
    @DisplayName("Негативный тест: некорректные даты проживания отклоняются")
    void bookingWithInvertedDatesIsRejected() {
        int stateBefore = repository.findAll().size();

        assertThrows(IllegalArgumentException.class,
                () -> service.book(1, room, CHECK_IN.plusDays(5), CHECK_IN));

        assertEquals(stateBefore, repository.findAll().size(), "Состояние не должно изменяться при отказе");
    }

    @Test
    @DisplayName("Негативный тест: нарушение минимальной продолжительности проживания")
    void stayShorterThanMinimumIsRejected() {
        int minimum = TestConfigs.dev().getMinNights();
        int stateBefore = repository.findAll().size();

        MinimumStayViolationException exception = assertThrows(MinimumStayViolationException.class,
                () -> service.book(1, room, CHECK_IN, CHECK_IN.plusDays(minimum - 1)));

        assertTrue(exception.getMessage().contains("booking.min.nights"));
        assertEquals(stateBefore, repository.findAll().size(), "Состояние не должно изменяться при отказе");
    }

    @Test
    @DisplayName("Негативный тест: бронирование без гостей отклоняется")
    void bookingWithoutGuestsIsRejected() {
        int stateBefore = repository.findAll().size();

        assertThrows(IllegalArgumentException.class,
                () -> service.book(Collections.emptyList(), room, CHECK_IN, CHECK_IN.plusDays(2)));

        assertEquals(stateBefore, repository.findAll().size(), "Состояние не должно изменяться при отказе");
    }

    @Test
    @DisplayName("Граничные значения: количество гостей 1 и лимит — успех, лимит + 1 — отказ")
    void boundaryGuestCountIsHandledCorrectly() {
        int limit = TestConfigs.dev().getMaxGuestsPerRoom();

        Booking minimal = service.book(1, room, CHECK_IN, CHECK_IN.plusDays(2));
        assertNotNull(minimal);
        assertEquals(1, minimal.getGuests().size());

        Booking maximum = service.book(limit, new Room(102, "Стандарт"), CHECK_IN, CHECK_IN.plusDays(2));
        assertNotNull(maximum);
        assertEquals(limit, maximum.getGuests().size());

        assertThrows(RoomCapacityExceededException.class,
                () -> service.book(limit + 1, new Room(103, "Стандарт"), CHECK_IN, CHECK_IN.plusDays(2)));
    }

    @Test
    @DisplayName("Граничные значения: срок проживания минимум - 1 — отказ, минимум и больше — успех")
    void boundaryMinimumNightsIsHandledCorrectly() {
        int minimum = TestConfigs.dev().getMinNights();

        assertThrows(MinimumStayViolationException.class,
                () -> service.book(1, room, CHECK_IN, CHECK_IN.plusDays(minimum - 1)));

        Booking exact = service.book(1, room, CHECK_IN, CHECK_IN.plusDays(minimum));
        assertNotNull(exact);

        Booking longer = service.book(1, new Room(104, "Стандарт"), CHECK_IN, CHECK_IN.plusDays(minimum + 1));
        assertNotNull(longer);
    }

    @Test
    @DisplayName("Состояние приложения не изменяется после серии отклонённых операций")
    void rejectedOperationsDoNotChangeState() {
        service.book(1, room, CHECK_IN, CHECK_IN.plusDays(3));
        int stateBefore = repository.findAll().size();
        Booking bookingBefore = repository.findAll().get(0);

        assertThrows(IllegalArgumentException.class,
                () -> service.book(-1, room, CHECK_IN.plusMonths(1), CHECK_IN.plusMonths(1).plusDays(2)));
        assertThrows(IllegalArgumentException.class,
                () -> service.book(0, room, CHECK_IN.plusMonths(1), CHECK_IN.plusMonths(1).plusDays(2)));
        assertThrows(RoomCapacityExceededException.class,
                () -> service.book(3, room, CHECK_IN.plusMonths(1), CHECK_IN.plusMonths(1).plusDays(2)));
        assertThrows(MinimumStayViolationException.class,
                () -> service.book(1, room, CHECK_IN.plusMonths(1), CHECK_IN.plusMonths(1).plusDays(1)));
        assertThrows(RoomAlreadyBookedException.class,
                () -> service.book(1, room, CHECK_IN, CHECK_IN.plusDays(3)));

        int stateAfter = repository.findAll().size();
        assertEquals(stateBefore, stateAfter, "Количество броней изменилось после отклонённых операций");
        assertEquals(bookingBefore.getId(), repository.findAll().get(0).getId());
        assertEquals(bookingBefore.getCheckIn(), repository.findAll().get(0).getCheckIn());
    }

    @Test
    @DisplayName("После отклонённых операций приложение продолжает работать")
    void applicationContinuesToWorkAfterRejectedOperations() {
        service.book(1, room, CHECK_IN, CHECK_IN.plusDays(3));

        assertThrows(RoomAlreadyBookedException.class,
                () -> service.book(1, room, CHECK_IN, CHECK_IN.plusDays(3)));

        Booking next = service.book(1, new Room(202, "Люкс"),
                CHECK_IN.plusMonths(1), CHECK_IN.plusMonths(1).plusDays(3));

        assertNotNull(next);
        assertEquals(2, repository.findAll().size());
    }

    @Test
    @DisplayName("Отказ не отменяет ранее созданное бронирование")
    void rejectedOperationDoesNotCancelExistingBooking() {
        Booking existing = service.book(new Guest(1, "Иванов"), room, CHECK_IN, CHECK_IN.plusDays(3));

        assertThrows(RoomAlreadyBookedException.class,
                () -> service.book(new Guest(2, "Петров"), room, CHECK_IN, CHECK_IN.plusDays(3)));

        assertTrue(!existing.isCancelled(), "Существующая бронь не должна отменяться из-за отказа");
        assertEquals(1, repository.findAll().size());
    }
}
