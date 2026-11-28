package hotel.service;

/**
 * Отказ в бронировании из-за превышения вместимости номера.
 *
 * <p>Значение максимального количества гостей задаётся параметром
 * {@code room.max.guests} в файле конфигурации окружения.</p>
 */
public class RoomCapacityExceededException extends BookingRuleException {

    public RoomCapacityExceededException(String message) {
        super(message);
    }
}
