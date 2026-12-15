package hotel.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Обычная реализация службы уведомлений: сообщение выводится в журнал.
 */
public class ConsoleNotificationService implements NotificationService {

    private static final Logger LOG = LoggerFactory.getLogger(ConsoleNotificationService.class);

    @Override
    public void sendNotification(String message) {
        LOG.info("Уведомление отправлено: {}", message);
    }
}
