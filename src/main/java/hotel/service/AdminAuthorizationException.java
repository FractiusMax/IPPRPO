package hotel.service;

/**
 * Отказ в административной операции из-за неверного или отсутствующего секрета.
 *
 * <p>Значение секрета передаётся через Jenkins Credentials и никогда не
 * выводится в журнал: сообщение исключения содержит только описание причины.</p>
 */
public class AdminAuthorizationException extends BookingRuleException {

    public AdminAuthorizationException(String message) {
        super(message);
    }
}
