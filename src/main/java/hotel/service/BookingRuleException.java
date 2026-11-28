package hotel.service;

/**
 * Нарушение правила бронирования, заданного конфигурацией окружения.
 *
 * <p>Используется как общий тип для ошибок, которые возникают из-за
 * ограничений окружения: переполнения вместимости номера, нарушения
 * минимальной продолжительности проживания и отказа в административной
 * операции.</p>
 */
public class BookingRuleException extends RuntimeException {

    public BookingRuleException(String message) {
        super(message);
    }
}
