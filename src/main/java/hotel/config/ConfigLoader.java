package hotel.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * Загрузка и проверка конфигурации приложения из внешнего файла.
 *
 * <p>Порядок выбора файла конфигурации:</p>
 * <ol>
 *     <li>системное свойство Java {@code -Dapp.config=путь};</li>
 *     <li>переменная окружения {@code APP_CONFIG=путь};</li>
 *     <li>иначе конфигурация считается незаданной и выбрасывается
 *     {@link ConfigurationException}.</li>
 * </ol>
 *
 * <p>Все обязательные параметры проверяются: отсутствие параметра, пустое
 * значение, нечисловое значение, выход за границы и неподдерживаемое
 * окружение приводят к {@link ConfigurationException} с понятным описанием.
 * Молчаливая подмена ошибочных значений не выполняется.</p>
 */
public final class ConfigLoader {

    public static final String CONFIG_PATH_PROPERTY = "app.config";

    public static final String CONFIG_PATH_ENV = "APP_CONFIG";

    public static final String KEY_APP_NAME = "app.name";

    public static final String KEY_ENVIRONMENT = "app.environment";

    public static final String KEY_MAX_GUESTS = "room.max.guests";

    public static final String KEY_MIN_NIGHTS = "booking.min.nights";

    public static final String KEY_ADMIN_TOKEN_SHA256 = "admin.token.sha256";

    public static final String KEY_LOGGING_LEVEL = "logging.level";

    private static final Set<String> SUPPORTED_ENVIRONMENTS = Set.of("dev", "test", "prod");

    private static final Set<String> SUPPORTED_LOGGING_LEVELS = Set.of("TRACE", "DEBUG", "INFO", "WARN", "ERROR");

    private static final String DEFAULT_LOGGING_LEVEL = "INFO";

    private static final String SHA256_PATTERN = "^[0-9a-fA-F]{64}$";

    private static final Pattern SHA256 = Pattern.compile(SHA256_PATTERN);

    private static final Logger LOG = LoggerFactory.getLogger(ConfigLoader.class);

    private ConfigLoader() {
    }

    /**
     * Загружает конфигурацию из файла, указанного в системном свойстве или
     * переменной окружения.
     *
     * @return готовая и проверенная конфигурация
     * @throws ConfigurationException если путь не задан, файл отсутствует или конфигурация некорректна
     */
    public static ApplicationConfig load() {
        String path = resolveConfigPath(System.getProperty(CONFIG_PATH_PROPERTY), System.getenv(CONFIG_PATH_ENV));
        if (path == null) {
            throw new ConfigurationException("Путь к файлу конфигурации не задан. "
                    + "Передайте его системным свойством -D" + CONFIG_PATH_PROPERTY + "=путь "
                    + "или переменной окружения " + CONFIG_PATH_ENV + "=путь");
        }
        return load(Path.of(path));
    }

    /**
     * Определяет путь к файлу конфигурации с учётом приоритета источников.
     *
     * @param propertyValue значение системного свойства {@code app.config}
     * @param environmentValue значение переменной окружения {@code APP_CONFIG}
     * @return выбранный путь или {@code null}, если ни один источник не задан
     */
    public static String resolveConfigPath(String propertyValue, String environmentValue) {
        if (propertyValue != null && !propertyValue.trim().isEmpty()) {
            return propertyValue.trim();
        }
        if (environmentValue != null && !environmentValue.trim().isEmpty()) {
            return environmentValue.trim();
        }
        return null;
    }

    /**
     * Загружает и проверяет конфигурацию из указанного файла.
     *
     * @param path путь к файлу конфигурации
     * @return готовая и проверенная конфигурация
     * @throws ConfigurationException если файл отсутствует или конфигурация некорректна
     */
    public static ApplicationConfig load(Path path) {
        if (path == null) {
            throw new ConfigurationException("Путь к файлу конфигурации не задан");
        }
        Path absolute = path.toAbsolutePath();
        if (!Files.isRegularFile(absolute)) {
            throw new ConfigurationException("Файл конфигурации не найден: " + absolute);
        }

        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(absolute, StandardCharsets.UTF_8)) {
            properties.load(reader);
        } catch (IOException e) {
            throw new ConfigurationException("Не удалось прочитать файл конфигурации: " + absolute, e);
        }

        LOG.info("Чтение файла конфигурации: {}", absolute);
        return fromProperties(properties, absolute);
    }

    /**
     * Проверяет набор параметров и строит конфигурацию приложения.
     *
     * @param properties загруженные параметры
     * @param source путь к файлу конфигурации для диагностики
     * @return готовая и проверенная конфигурация
     * @throws ConfigurationException если какой-либо параметр некорректен
     */
    public static ApplicationConfig fromProperties(Properties properties, Path source) {
        String appName = requireText(properties, KEY_APP_NAME);
        String environment = requireText(properties, KEY_ENVIRONMENT);
        int maxGuests = requirePositiveInt(properties, KEY_MAX_GUESTS);
        int minNights = requirePositiveInt(properties, KEY_MIN_NIGHTS);
        String adminTokenSha256 = requireText(properties, KEY_ADMIN_TOKEN_SHA256);
        String loggingLevel = optionalLoggingLevel(properties);

        if (!SUPPORTED_ENVIRONMENTS.contains(environment)) {
            throw new ConfigurationException(KEY_ENVIRONMENT,
                    "Неподдерживаемое окружение '" + environment + "'. Допустимые значения: "
                            + String.join(", ", new TreeSet<>(SUPPORTED_ENVIRONMENTS)));
        }
        if (!SHA256.matcher(adminTokenSha256).matches()) {
            throw new ConfigurationException(KEY_ADMIN_TOKEN_SHA256,
                    "Ожидается SHA-256 отпечаток секрета (64 шестнадцатеричных символа), получено: '"
                            + adminTokenSha256 + "'");
        }

        LOG.info("Конфигурация окружения '{}' загружена и проверена: {}", environment, source);
        return new ApplicationConfig(appName, environment, maxGuests, minNights,
                adminTokenSha256.toLowerCase(), loggingLevel, source);
    }

    private static String requireText(Properties properties, String key) {
        String value = properties.getProperty(key);
        if (value == null) {
            throw new ConfigurationException(key,
                    "Обязательный параметр '" + key + "' отсутствует в файле конфигурации");
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            throw new ConfigurationException(key,
                    "Обязательный параметр '" + key + "' задан пустым значением");
        }
        return trimmed;
    }

    private static int requirePositiveInt(Properties properties, String key) {
        String value = requireText(properties, key);
        int number;
        try {
            number = Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new ConfigurationException(key,
                    "Параметр '" + key + "' должен быть целым числом, получено: '" + value + "'");
        }
        if (number < 1) {
            throw new ConfigurationException(key,
                    "Параметр '" + key + "' должен быть не меньше 1, получено: " + number);
        }
        return number;
    }

    private static String optionalLoggingLevel(Properties properties) {
        String value = properties.getProperty(KEY_LOGGING_LEVEL);
        if (value == null || value.trim().isEmpty()) {
            return DEFAULT_LOGGING_LEVEL;
        }
        String level = value.trim().toUpperCase();
        if (!SUPPORTED_LOGGING_LEVELS.contains(level)) {
            throw new ConfigurationException(KEY_LOGGING_LEVEL,
                    "Недопустимый уровень журналирования '" + value + "'. Допустимые значения: "
                            + String.join(", ", new TreeSet<>(SUPPORTED_LOGGING_LEVELS)));
        }
        return level;
    }
}
