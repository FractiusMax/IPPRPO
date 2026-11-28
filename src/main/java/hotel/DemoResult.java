package hotel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Результат демонстрационного сценария.
 *
 * <p>Содержит перечень выполненных проверок и список обнаруженных расхождений.
 * Пустой список ошибок означает, что приложение отработало согласно
 * конфигурации выбранного окружения.</p>
 */
public final class DemoResult {

    private final List<String> steps = new ArrayList<>();

    private final List<String> failures = new ArrayList<>();

    /**
     * Фиксирует успешно выполненную проверку.
     *
     * @param name название проверки
     * @param detail подробности результата
     */
    public void step(String name, String detail) {
        steps.add(name + ": " + detail);
    }

    /**
     * Фиксирует обнаруженное расхождение.
     *
     * @param name название проверки
     * @param detail описание расхождения
     */
    public void fail(String name, String detail) {
        failures.add(name + ": " + detail);
    }

    public boolean isOk() {
        return failures.isEmpty();
    }

    public List<String> getSteps() {
        return Collections.unmodifiableList(steps);
    }

    public List<String> getFailures() {
        return Collections.unmodifiableList(failures);
    }
}
