package hotel.config;

/**
 * Ошибка конфигурации приложения.
 *
 * <p>Выбрасывается в следующих случаях:</p>
 * <ul>
 *     <li>не указан путь к файлу конфигурации;</li>
 *     <li>файл конфигурации не найден или не может быть прочитан;</li>
 *     <li>отсутствует обязательный параметр;</li>
 *     <li>значение параметра не является числом или выходит за допустимые границы;</li>
 *     <li>указано неподдерживаемое окружение.</li>
 * </ul>
 *
 * <p>Приложение не должно продолжать работу, подменяя ошибочную конфигурацию
 * произвольными значениями по умолчанию: вместо этого оно сообщает о причине
 * и завершает работу с ненулевым кодом возврата.</p>
 */
public class ConfigurationException extends RuntimeException {

    private final String parameter;

    public ConfigurationException(String message) {
        this(null, message, null);
    }

    public ConfigurationException(String message, Throwable cause) {
        this(null, message, cause);
    }

    public ConfigurationException(String parameter, String message) {
        this(parameter, message, null);
    }

    public ConfigurationException(String parameter, String message, Throwable cause) {
        super(message, cause);
        this.parameter = parameter;
    }

    /**
     * Возвращает имя параметра, который вызвал ошибку.
     *
     * @return имя параметра или {@code null}, если ошибка не связана с отдельным параметром
     */
    public String getParameter() {
        return parameter;
    }
}
