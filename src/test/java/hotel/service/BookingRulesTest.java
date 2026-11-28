package hotel.service;

import hotel.TestConfigs;
import hotel.config.ApplicationConfig;
import hotel.model.Booking;
import hotel.model.Guest;
import hotel.model.Room;
import hotel.repository.InMemoryBookingRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ЛР №7: проверка того, что ограничения окружения действительно влияют
 * на поведение бизнес-логики.
 */
class BookingRulesTest {

    private static final LocalDate CHECK_IN = LocalDate.of(2026, 9, 1);

    private InMemoryBookingRepository repository;

    private Room room;

    @BeforeEach
    void setUp() {
        repository = new InMemoryBookingRepository();
        room = new Room(101, "Стандарт");
    }

    @Test
    void bookingWithinConfiguredCapacityIsAllowed() {
        BookingService service = new BookingService(repository, TestConfigs.dev());

        Booking booking = service.book(guests(2), room, CHECK_IN, CHECK_IN.plusDays(2));

        assertEquals(2, booking.getGuests().size());
        assertEquals(1, repository.findAll().size());
    }

    @Test
    void bookingOverConfiguredCapacityIsRejected() {
        BookingService service = new BookingService(repository, TestConfigs.dev());

        RoomCapacityExceededException exception = assertThrows(RoomCapacityExceededException.class,
                () -> service.book(guests(3), room, CHECK_IN, CHECK_IN.plusDays(2)));

        assertTrue(exception.getMessage().contains("room.max.guests"));
        assertTrue(exception.getMessage().contains("dev"));
        assertEquals(0, repository.findAll().size());
    }

    @Test
    void stayShorterThanConfiguredMinimumIsRejected() {
        BookingService service = new BookingService(repository, TestConfigs.dev());

        MinimumStayViolationException exception = assertThrows(MinimumStayViolationException.class,
                () -> service.book(guests(1), room, CHECK_IN, CHECK_IN.plusDays(1)));

        assertTrue(exception.getMessage().contains("booking.min.nights"));
        assertEquals(0, repository.findAll().size());
    }

    @Test
    void stayEqualToConfiguredMinimumIsAllowed() {
        BookingService service = new BookingService(repository, TestConfigs.dev());

        Booking booking = service.book(guests(1), room, CHECK_IN, CHECK_IN.plusDays(2));

        assertFalse(booking.isCancelled());
    }

    @Test
    void testEnvironmentAcceptsMoreGuestsAndLongerStay() {
        BookingService service = new BookingService(repository, TestConfigs.test());

        Booking booking = service.book(guests(4), room, CHECK_IN, CHECK_IN.plusDays(5));

        assertEquals(4, booking.getGuests().size());
    }

    @Test
    void sameRequestIsRejectedInDevAndAcceptedInTest() {
        BookingService devService = new BookingService(repository, TestConfigs.dev());
        BookingService testService = new BookingService(new InMemoryBookingRepository(), TestConfigs.test());

        assertThrows(RoomCapacityExceededException.class,
                () -> devService.book(guests(3), room, CHECK_IN, CHECK_IN.plusDays(5)));

        Booking booking = testService.book(guests(3), room, CHECK_IN, CHECK_IN.plusDays(5));

        assertEquals(3, booking.getGuests().size());
    }

    @Test
    void administrativeCancellationIsAllowedWithCorrectSecret() {
        BookingService service = new BookingService(repository, TestConfigs.dev());
        Booking booking = service.book(guests(1), room, CHECK_IN, CHECK_IN.plusDays(2));

        service.cancelByAdmin(booking, TestConfigs.ADMIN_TOKEN);

        assertTrue(booking.isCancelled());
        assertEquals("административная отмена", booking.getCancelReason());
    }

    @Test
    void administrativeCancellationIsRejectedWithWrongSecret() {
        BookingService service = new BookingService(repository, TestConfigs.dev());
        Booking booking = service.book(guests(1), room, CHECK_IN, CHECK_IN.plusDays(2));

        assertThrows(AdminAuthorizationException.class,
                () -> service.cancelByAdmin(booking, "wrong-test-token"));

        assertFalse(booking.isCancelled());
    }

    @Test
    void administrativeCancellationIsRejectedWithoutSecret() {
        BookingService service = new BookingService(repository, TestConfigs.dev());
        Booking booking = service.book(guests(1), room, CHECK_IN, CHECK_IN.plusDays(2));

        assertThrows(AdminAuthorizationException.class,
                () -> service.cancelByAdmin(booking, null));
        assertThrows(AdminAuthorizationException.class,
                () -> service.cancelByAdmin(booking, "   "));

        assertFalse(booking.isCancelled());
    }

    @Test
    void serviceKeepsConfigurationProvidedThroughConstructor() {
        ApplicationConfig config = TestConfigs.test();
        BookingService service = new BookingService(repository, config);

        assertEquals("test", service.getConfig().getEnvironment());
        assertEquals(4, service.getConfig().getMaxGuestsPerRoom());
    }

    private List<Guest> guests(int count) {
        List<Guest> guests = new ArrayList<>();
        for (int index = 1; index <= count; index++) {
            guests.add(new Guest(index, "Гость-" + index));
        }
        return guests;
    }
}
