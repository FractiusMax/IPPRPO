package hotel.model;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

/**
 * Бронь номера: гости, номер и период проживания.
 */
public class Booking {

    private final int id;

    private final List<Guest> guests;

    private final Room room;

    private final LocalDate checkIn;

    private final LocalDate checkOut;

    private boolean cancelled;

    private String cancelReason;

    public Booking(int id, Guest guest, Room room, LocalDate checkIn, LocalDate checkOut) {
        this(id, Collections.singletonList(guest), room, checkIn, checkOut);
    }

    public Booking(int id, List<Guest> guests, Room room, LocalDate checkIn, LocalDate checkOut) {
        if (guests == null || guests.isEmpty()) {
            throw new IllegalArgumentException("В брони должен быть хотя бы один гость");
        }
        if (checkIn == null || checkOut == null) {
            throw new IllegalArgumentException("Даты не могут быть null");
        }
        if (!checkOut.isAfter(checkIn)) {
            throw new IllegalArgumentException("Дата выезда должна быть позже даты заезда");
        }
        this.id = id;
        this.guests = List.copyOf(guests);
        this.room = room;
        this.checkIn = checkIn;
        this.checkOut = checkOut;
    }

    public int getId() {
        return id;
    }

    /**
     * Возвращает первого гостя брони.
     *
     * @return первый гость брони
     */
    public Guest getGuest() {
        return guests.get(0);
    }

    /**
     * Возвращает всех гостей брони.
     *
     * @return неизменяемый список гостей
     */
    public List<Guest> getGuests() {
        return guests;
    }

    public Room getRoom() {
        return room;
    }

    public LocalDate getCheckIn() {
        return checkIn;
    }

    public LocalDate getCheckOut() {
        return checkOut;
    }

    public boolean isCancelled() {
        return cancelled;
    }

    public String getCancelReason() {
        return cancelReason;
    }

    /**
     * Отменяет бронирование.
     *
     * @param reason причина отмены
     */
    public void cancel(String reason) {
        this.cancelled = true;
        this.cancelReason = reason;
    }

    /**
     * Проверяет, пересекается ли период бронирования с заданным периодом.
     *
     * @param otherIn  дата заезда другого периода
     * @param otherOut дата выезда другого периода
     * @return true, если периоды пересекаются
     */
    public boolean overlapsWith(LocalDate otherIn, LocalDate otherOut) {
        return checkIn.isBefore(otherOut) && otherIn.isBefore(checkOut);
    }

    @Override
    public String toString() {
        return "Booking{id=" + id
                + ", guests=" + guests
                + ", room=" + room
                + ", checkIn=" + checkIn
                + ", checkOut=" + checkOut
                + (cancelled ? ", cancelled=true, cancelReason=" + cancelReason : "")
                + "}";
    }
}
