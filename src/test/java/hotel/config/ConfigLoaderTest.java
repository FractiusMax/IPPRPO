package hotel.config;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ЛР №7: проверка загрузки и валидации конфигурации окружения.
 */
class ConfigLoaderTest {

    private static final String VALID_DEVELOPMENT = "app.name=HotelSystem\n"
            + "app.environment=dev\n"
            + "room.max.guests=2\n"
            + "booking.min.nights=2\n"
            + "admin.token.sha256=d004b4a1ed33f9a3c9306c686938092d62165837e2120cbafa172c9fe8d6a44a\n";

    @TempDir
    private Path tempDir;

    @Test
    void loadsDevelopmentConfigurationFromProjectRoot() {
        ApplicationConfig config = ConfigLoader.load(Path.of("config", "dev.properties"));

        assertEquals("dev", config.getEnvironment());
        assertEquals("HotelSystem", config.getAppName());
        assertEquals(2, config.getMaxGuestsPerRoom());
        assertEquals(2, config.getMinNights());
        assertEquals("INFO", config.getLoggingLevel());
    }

    @Test
    void loadsTestConfigurationFromProjectRoot() {
        ApplicationConfig config = ConfigLoader.load(Path.of("config", "test.properties"));

        assertEquals("test", config.getEnvironment());
        assertEquals(4, config.getMaxGuestsPerRoom());
        assertEquals(5, config.getMinNights());
    }

    @Test
    void developmentAndTestConfigurationsDifferByAtLeastTwoParameters() {
        ApplicationConfig dev = ConfigLoader.load(Path.of("config", "dev.properties"));
        ApplicationConfig test = ConfigLoader.load(Path.of("config", "test.properties"));

        int differences = 0;
        if (!dev.getEnvironment().equals(test.getEnvironment())) {
            differences++;
        }
        if (dev.getMaxGuestsPerRoom() != test.getMaxGuestsPerRoom()) {
            differences++;
        }
        if (dev.getMinNights() != test.getMinNights()) {
            differences++;
        }

        assertTrue(differences >= 2, "Конфигурации dev и test должны отличаться минимум по двум параметрам");
        assertNotEquals(dev.getMaxGuestsPerRoom(), test.getMaxGuestsPerRoom());
        assertNotEquals(dev.getMinNights(), test.getMinNights());
    }

    @Test
    void systemPropertyHasPriorityOverEnvironmentVariable() {
        assertEquals("config/dev.properties",
                ConfigLoader.resolveConfigPath("config/dev.properties", "config/test.properties"));
        assertEquals("config/test.properties",
                ConfigLoader.resolveConfigPath(null, "config/test.properties"));
        assertEquals("config/test.properties",
                ConfigLoader.resolveConfigPath("   ", "config/test.properties"));
        assertNull(ConfigLoader.resolveConfigPath(null, null));
        assertNull(ConfigLoader.resolveConfigPath("  ", "  "));
    }

    @Test
    void reportsUnspecifiedConfigurationPath() {
        Assumptions.assumeTrue(System.getenv(ConfigLoader.CONFIG_PATH_ENV) == null,
                "Переменная окружения APP_CONFIG установлена, проверка пропущена");
        Assumptions.assumeTrue(System.getProperty(ConfigLoader.CONFIG_PATH_PROPERTY) == null,
                "Системное свойство app.config установлено, проверка пропущена");

        ConfigurationException exception = assertThrows(ConfigurationException.class, ConfigLoader::load);

        assertTrue(exception.getMessage().contains("не задан"));
    }

    @Test
    void reportsMissingConfigurationFile() {
        ConfigurationException exception = assertThrows(ConfigurationException.class,
                () -> ConfigLoader.load(tempDir.resolve("absent.properties")));

        assertTrue(exception.getMessage().contains("не найден"));
    }

    @Test
    void reportsMissingMandatoryParameter() {
        Properties properties = validProperties();
        properties.remove(ConfigLoader.KEY_MAX_GUESTS);

        ConfigurationException exception = assertThrows(ConfigurationException.class,
                () -> ConfigLoader.fromProperties(properties, tempDir.resolve("broken.properties")));

        assertEquals(ConfigLoader.KEY_MAX_GUESTS, exception.getParameter());
        assertTrue(exception.getMessage().contains("отсутствует"));
    }

    @Test
    void reportsEmptyMandatoryValue() {
        Properties properties = validProperties();
        properties.setProperty(ConfigLoader.KEY_APP_NAME, "   ");

        ConfigurationException exception = assertThrows(ConfigurationException.class,
                () -> ConfigLoader.fromProperties(properties, tempDir.resolve("broken.properties")));

        assertEquals(ConfigLoader.KEY_APP_NAME, exception.getParameter());
        assertTrue(exception.getMessage().contains("пустым"));
    }

    @Test
    void reportsNonNumericValue() {
        Properties properties = validProperties();
        properties.setProperty(ConfigLoader.KEY_MIN_NIGHTS, "abc");

        ConfigurationException exception = assertThrows(ConfigurationException.class,
                () -> ConfigLoader.fromProperties(properties, tempDir.resolve("broken.properties")));

        assertEquals(ConfigLoader.KEY_MIN_NIGHTS, exception.getParameter());
        assertTrue(exception.getMessage().contains("целым числом"));
    }

    @Test
    void reportsNonPositiveValue() {
        Properties properties = validProperties();
        properties.setProperty(ConfigLoader.KEY_MAX_GUESTS, "0");

        ConfigurationException exception = assertThrows(ConfigurationException.class,
                () -> ConfigLoader.fromProperties(properties, tempDir.resolve("broken.properties")));

        assertEquals(ConfigLoader.KEY_MAX_GUESTS, exception.getParameter());
        assertTrue(exception.getMessage().contains("не меньше 1"));
    }

    @Test
    void reportsUnsupportedEnvironment() {
        Properties properties = validProperties();
        properties.setProperty(ConfigLoader.KEY_ENVIRONMENT, "staging");

        ConfigurationException exception = assertThrows(ConfigurationException.class,
                () -> ConfigLoader.fromProperties(properties, tempDir.resolve("broken.properties")));

        assertEquals(ConfigLoader.KEY_ENVIRONMENT, exception.getParameter());
        assertTrue(exception.getMessage().contains("Неподдерживаемое окружение"));
    }

    @Test
    void reportsInvalidAdminTokenFingerprint() {
        Properties properties = validProperties();
        properties.setProperty(ConfigLoader.KEY_ADMIN_TOKEN_SHA256, "not-a-fingerprint");

        ConfigurationException exception = assertThrows(ConfigurationException.class,
                () -> ConfigLoader.fromProperties(properties, tempDir.resolve("broken.properties")));

        assertEquals(ConfigLoader.KEY_ADMIN_TOKEN_SHA256, exception.getParameter());
        assertTrue(exception.getMessage().contains("SHA-256"));
    }

    @Test
    void appliesDefaultLoggingLevelWhenParameterIsAbsent() {
        Properties properties = validProperties();
        properties.remove(ConfigLoader.KEY_LOGGING_LEVEL);

        ApplicationConfig config = ConfigLoader.fromProperties(properties, tempDir.resolve("ok.properties"));

        assertEquals("INFO", config.getLoggingLevel());
    }

    @Test
    void reportsUnsupportedLoggingLevel() {
        Properties properties = validProperties();
        properties.setProperty(ConfigLoader.KEY_LOGGING_LEVEL, "VERBOSE");

        ConfigurationException exception = assertThrows(ConfigurationException.class,
                () -> ConfigLoader.fromProperties(properties, tempDir.resolve("broken.properties")));

        assertEquals(ConfigLoader.KEY_LOGGING_LEVEL, exception.getParameter());
    }

    @Test
    void loadsConfigurationFromExternalFileCreatedAtRuntime() throws IOException {
        Path file = tempDir.resolve("runtime.properties");
        Files.writeString(file, VALID_DEVELOPMENT, StandardCharsets.UTF_8);

        ApplicationConfig config = ConfigLoader.load(file);

        assertEquals("dev", config.getEnvironment());
        assertEquals(2, config.getMaxGuestsPerRoom());
        assertEquals(file.toAbsolutePath(), config.getSource());
    }

    private Properties validProperties() {
        Properties properties = new Properties();
        properties.setProperty(ConfigLoader.KEY_APP_NAME, "HotelSystem");
        properties.setProperty(ConfigLoader.KEY_ENVIRONMENT, "dev");
        properties.setProperty(ConfigLoader.KEY_MAX_GUESTS, "2");
        properties.setProperty(ConfigLoader.KEY_MIN_NIGHTS, "2");
        properties.setProperty(ConfigLoader.KEY_ADMIN_TOKEN_SHA256,
                "d004b4a1ed33f9a3c9306c686938092d62165837e2120cbafa172c9fe8d6a44a");
        return properties;
    }
}
