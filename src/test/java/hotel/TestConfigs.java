package hotel;

import hotel.config.ApplicationConfig;
import hotel.config.SecretHasher;

/**
 * Тестовые конфигурации окружения для модульных тестов.
 *
 * <p>Значения повторяют содержимое файлов {@code config/dev.properties} и
 * {@code config/test.properties}, чтобы тесты не зависели от файловой системы.
 * Отпечаток секрета вычисляется тем же алгоритмом, что и в приложении.</p>
 */
public final class TestConfigs {

    public static final String ADMIN_TOKEN = "hotel-admin-token-lr7-demo";

    private TestConfigs() {
    }

    /**
     * Конфигурация окружения разработки: 2 гостя, не менее 2 суток.
     *
     * @return конфигурация dev
     */
    public static ApplicationConfig dev() {
        return new ApplicationConfig("HotelSystem", "dev", 2, 2,
                SecretHasher.sha256Hex(ADMIN_TOKEN), "INFO", null);
    }

    /**
     * Конфигурация тестового окружения: 4 гостя, не менее 5 суток.
     *
     * @return конфигурация test
     */
    public static ApplicationConfig test() {
        return new ApplicationConfig("HotelSystem", "test", 4, 5,
                SecretHasher.sha256Hex(ADMIN_TOKEN), "INFO", null);
    }
}
