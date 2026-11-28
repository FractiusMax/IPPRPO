package hotel.service;

/**
 * Отказ в бронировании из-за нарушения минимальной продолжительности проживания.
 *
 * <p>Значение минимального срока задаётся параметром
 * {@code booking.min.nights} в файле конфигурации окружения.</p>
 */
public class MinimumStayViolationException extends BookingRuleException {

    public MinimumStayViolationException(String message) {
        super(message);
    }
}
