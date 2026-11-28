package hotel.config;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ЛР №7: проверка объекта конфигурации и вычисления отпечатка секрета.
 */
class ApplicationConfigTest {

    @Test
    void exposesAllLoadedParameters() {
        ApplicationConfig config = new ApplicationConfig("HotelSystem", "test", 4, 5,
                "d004b4a1ed33f9a3c9306c686938092d62165837e2120cbafa172c9fe8d6a44a", "DEBUG",
                Path.of("config", "test.properties"));

        assertEquals("HotelSystem", config.getAppName());
        assertEquals("test", config.getEnvironment());
        assertEquals(4, config.getMaxGuestsPerRoom());
        assertEquals(5, config.getMinNights());
        assertEquals("DEBUG", config.getLoggingLevel());
        assertEquals(Path.of("config", "test.properties"), config.getSource());
    }

    @Test
    void describesConfigurationForJournal() {
        ApplicationConfig config = new ApplicationConfig("HotelSystem", "dev", 2, 2, "hash", "INFO", null);

        String description = config.describe();

        assertTrue(description.contains("app.environment=dev"));
        assertTrue(description.contains("room.max.guests=2"));
        assertTrue(description.contains("booking.min.nights=2"));
        assertNull(config.getSource());
    }

    @Test
    void computesKnownSha256Fingerprints() {
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
                SecretHasher.sha256Hex(""));
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                SecretHasher.sha256Hex("abc"));
    }

    @Test
    void configurationFilesContainFingerprintOfDocumentedTestToken() {
        ApplicationConfig dev = ConfigLoader.load(Path.of("config", "dev.properties"));
        ApplicationConfig test = ConfigLoader.load(Path.of("config", "test.properties"));

        String expected = SecretHasher.sha256Hex("hotel-admin-token-lr7-demo");

        assertEquals(expected, dev.getAdminTokenSha256());
        assertEquals(expected, test.getAdminTokenSha256());
    }
}
