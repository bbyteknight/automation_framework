package gatling;

import com.github.tomakehurst.wiremock.WireMockServer;
import io.gatling.javaapi.core.Simulation;

import java.time.Duration;

import static io.gatling.javaapi.core.CoreDsl.global;
import static io.gatling.javaapi.core.CoreDsl.rampUsers;

/**
 * Smoke-load scenario: a handful of users, verifying the {@code /objects} round trip holds up
 * under light, steady traffic before a heavier stress run (see {@link ObjectApiStressSimulation}).
 * Run via {@code mvn gatling:test -Dgatling.simulationClass=gatling.ObjectApiSmokeLoadSimulation}
 * — see CONTRIBUTING.md "Performance testing (Gatling)".
 */
public class ObjectApiSmokeLoadSimulation extends Simulation {

    private WireMockServer stubbedBackend;

    {
        setUp(ObjectApiScenarios.objectLifecycleScenario()
                .injectOpen(rampUsers(5).during(Duration.ofSeconds(10))))
                .protocols(ObjectApiScenarios.httpProtocol())
                .assertions(
                        global().responseTime().percentile(95).lt(500),
                        global().failedRequests().percent().lte(0.0));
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
