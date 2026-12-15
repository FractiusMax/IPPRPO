package hotel.service;

/**
 * Отказ дополнительной операции отправки уведомления.
 *
 * <p>Исключение выбрасывается реализацией {@link NotificationService}, когда
 * служба уведомлений недоступна. Основная операция бронирования при этом
 * сохраняет свой результат: отказ зависимости обрабатывается отдельно.</p>
 */
public class NotificationException extends RuntimeException {

    public NotificationException(String message) {
        super(message);
    }

    public NotificationException(String message, Throwable cause) {
        super(message, cause);
    }
}
