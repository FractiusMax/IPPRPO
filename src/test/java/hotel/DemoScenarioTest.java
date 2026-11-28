package hotel;

import hotel.config.ApplicationConfig;
import hotel.repository.InMemoryBookingRepository;
import hotel.service.BookingService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ЛР №8: дымовая проверка демонстрационного сценария, который запускается
 * на развёрнутом JAR-файле.
 */
class DemoScenarioTest {

    @Test
    void scenarioPassesInDevelopmentEnvironment() {
        ApplicationConfig config = TestConfigs.dev();
        BookingService service = new BookingService(new InMemoryBookingRepository(), config);

        DemoResult result = new DemoScenario(service, config).run();

        assertTrue(result.getFailures().isEmpty(), "Ошибки сценария: " + result.getFailures());
        assertTrue(result.isOk());
        assertTrue(hasStep(result, DemoScenario.STEP_BOOKING_CREATED));
        assertTrue(hasStep(result, DemoScenario.STEP_CAPACITY_REJECTED));
        assertTrue(hasStep(result, DemoScenario.STEP_MIN_NIGHTS_REJECTED));
    }

    @Test
    void scenarioPassesInTestEnvironment() {
        ApplicationConfig config = TestConfigs.test();
        BookingService service = new BookingService(new InMemoryBookingRepository(), config);

        DemoResult result = new DemoScenario(service, config).run();

        assertTrue(result.getFailures().isEmpty(), "Ошибки сценария: " + result.getFailures());
        assertTrue(hasStep(result, DemoScenario.STEP_BOOKING_CREATED));
    }

    @Test
    void scenarioUsesLimitsOfSelectedEnvironment() {
        ApplicationConfig config = TestConfigs.test();
        BookingService service = new BookingService(new InMemoryBookingRepository(), config);

        DemoResult result = new DemoScenario(service, config).run();

        assertTrue(result.getSteps().stream()
                        .anyMatch(step -> step.contains(DemoScenario.STEP_BOOKING_CREATED)
                                && step.contains("гостей: 4")
                                && step.contains("суток: 5")),
                "Сценарий должен использовать ограничения окружения test: " + result.getSteps());
    }

    private boolean hasStep(DemoResult result, String name) {
        return result.getSteps().stream().anyMatch(step -> step.startsWith(name));
    }
}
