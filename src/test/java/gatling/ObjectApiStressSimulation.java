package gatling;

import com.github.tomakehurst.wiremock.WireMockServer;
import io.gatling.javaapi.core.Simulation;

import java.time.Duration;

import static io.gatling.javaapi.core.CoreDsl.global;
import static io.gatling.javaapi.core.CoreDsl.rampUsersPerSec;

/**
 * Stress scenario: ramps arrival rate well past the smoke-load baseline (see {@link
 * ObjectApiSmokeLoadSimulation}) to find where the {@code /objects} round trip starts degrading.
 * Thresholds are deliberately looser than the smoke run's — the point of a stress test is to
 * confirm the system degrades gracefully under load it isn't sized for, not to demand smoke-load
 * latency at 10x the traffic. Run via
 * {@code mvn gatling:test -Dgatling.simulationClass=gatling.ObjectApiStressSimulation} — see
 * CONTRIBUTING.md "Performance testing (Gatling)".
 */
public class ObjectApiStressSimulation extends Simulation {

    private WireMockServer stubbedBackend;

    {
        setUp(ObjectApiScenarios.objectLifecycleScenario()
                .injectOpen(rampUsersPerSec(1).to(50).during(Duration.ofSeconds(30))))
                .protocols(ObjectApiScenarios.httpProtocol())
                .assertions(
                        global().responseTime().percentile(95).lt(2000),
                        global().failedRequests().percent().lte(1.0));
    }

    @Override
    public void before() {
        stubbedBackend = ObjectApiScenarios.startStubbedBackend();
    }

    @Override
    public void after() {
        if (stubbedBackend != null) {
            stubbedBackend.stop();
        }
    }
}
