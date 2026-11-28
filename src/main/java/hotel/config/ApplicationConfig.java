package hotel.config;

import java.nio.file.Path;

/**
 * Неизменяемый набор настроек приложения, загруженный из внешнего
 * конфигурационного файла.
 *
 * <p>Класс не читает файлы сам: загрузкой и проверкой значений занимается
 * {@link ConfigLoader}. Готовый объект передаётся бизнес-логике через
 * конструктор, поэтому параметры окружения доступны всем компонентам
 * приложения без повторного чтения конфигурации.</p>
 */
public final class ApplicationConfig {

    private final String appName;

    private final String environment;

    private final int maxGuestsPerRoom;

    private final int minNights;

    private final String adminTokenSha256;

    private final String loggingLevel;

    private final Path source;

    public ApplicationConfig(String appName, String environment, int maxGuestsPerRoom,
                             int minNights, String adminTokenSha256, String loggingLevel, Path source) {
        this.appName = appName;
        this.environment = environment;
        this.maxGuestsPerRoom = maxGuestsPerRoom;
        this.minNights = minNights;
        this.adminTokenSha256 = adminTokenSha256;
        this.loggingLevel = loggingLevel;
        this.source = source;
    }

    public String getAppName() {
        return appName;
    }

    public String getEnvironment() {
        return environment;
    }

    public int getMaxGuestsPerRoom() {
        return maxGuestsPerRoom;
    }

    public int getMinNights() {
        return minNights;
    }

    public String getAdminTokenSha256() {
        return adminTokenSha256;
    }

    public String getLoggingLevel() {
        return loggingLevel;
    }

    /**
     * Возвращает путь к файлу, из которого загружена конфигурация.
     *
     * @return путь к файлу конфигурации или {@code null}, если объект собран программно
     */
    public Path getSource() {
        return source;
    }

    /**
     * Формирует краткое описание конфигурации для журнала и консоли Jenkins.
     *
     * @return однострочное описание активных параметров
     */
    public String describe() {
        return "app.name=" + appName
                + ", app.environment=" + environment
                + ", room.max.guests=" + maxGuestsPerRoom
                + ", booking.min.nights=" + minNights
                + ", logging.level=" + loggingLevel;
    }
}
