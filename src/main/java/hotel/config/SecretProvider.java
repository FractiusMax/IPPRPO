package hotel.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Properties;

/**
 * Источник административного секрета.
 *
 * <p>Секрет поступает из защищённого канала и никогда не записывается
 * в обычные конфигурационные файлы, которые отправляются в Git. Используются
 * три источника в порядке убывания приоритета:</p>
 * <ol>
 *     <li>переменная окружения {@code HOTEL_ADMIN_TOKEN} — в Jenkins это
 *     значение подставляется из Credentials;</li>
 *     <li>системное свойство {@code -Dhotel.admin.token=...};</li>
 *     <li>локальный файл {@code config/local.properties} — используется при
 *     локальной проверке и добавлен в {@code .gitignore}.</li>
 * </ol>
 */
public final class SecretProvider {

    public static final String ADMIN_TOKEN_ENV = "HOTEL_ADMIN_TOKEN";

    public static final String ADMIN_TOKEN_PROPERTY = "hotel.admin.token";

    public static final String LOCAL_SECRETS_FILE = "config/local.properties";

    private static final String LOCAL_TOKEN_KEY = "app.admin.token";

    private static final Logger LOG = LoggerFactory.getLogger(SecretProvider.class);

    private SecretProvider() {
    }

    /**
     * Ищет административный секрет в доступных источниках.
     *
     * @return значение секрета или пустой результат, если секрет не передан
     */
    public static Optional<String> findAdminToken() {
        String fromEnvironment = System.getenv(ADMIN_TOKEN_ENV);
        if (isNotBlank(fromEnvironment)) {
            LOG.info("Административный секрет получен из переменной окружения {}", ADMIN_TOKEN_ENV);
            return Optional.of(fromEnvironment.trim());
        }

        String fromProperty = System.getProperty(ADMIN_TOKEN_PROPERTY);
        if (isNotBlank(fromProperty)) {
            LOG.info("Административный секрет получен из системного свойства {}", ADMIN_TOKEN_PROPERTY);
            return Optional.of(fromProperty.trim());
        }

        return readFromLocalFile();
    }

    private static Optional<String> readFromLocalFile() {
        Path path = Path.of(LOCAL_SECRETS_FILE);
        if (!Files.isRegularFile(path)) {
            LOG.info("Локальный файл с секретом {} не найден, секрет не передан", LOCAL_SECRETS_FILE);
            return Optional.empty();
        }

        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            properties.load(reader);
        } catch (IOException e) {
            LOG.warn("Не удалось прочитать локальный файл с секретом {}: {}", LOCAL_SECRETS_FILE, e.getMessage());
            return Optional.empty();
        }

        String value = properties.getProperty(LOCAL_TOKEN_KEY);
        if (isNotBlank(value)) {
            LOG.info("Административный секрет получен из локального файла {}", LOCAL_SECRETS_FILE);
            return Optional.of(value.trim());
        }
        return Optional.empty();
    }

    private static boolean isNotBlank(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
