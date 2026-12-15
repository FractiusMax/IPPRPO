package hotel.service;

/**
 * Тестовая реализация службы уведомлений, которая всегда отказывает.
 *
 * <p>Используется для моделирования отказа внешней зависимости
 * (ЛР №9, вариант 7 «Отель»): вместо выполнения операции возвращается
 * заранее предусмотренная ошибка, поэтому подключение к реальному внешнему
 * сервису не требуется.</p>
 */
public class FailingNotificationService implements NotificationService {

    @Override
    public void sendNotification(String message) {
        throw new NotificationException("Служба уведомлений недоступна: " + message);
    }
}
