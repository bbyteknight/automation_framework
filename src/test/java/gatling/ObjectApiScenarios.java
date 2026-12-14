package gatling;

import api.models.request.CreateObjectRequest;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import config.ConfigReader;
import exceptions.FrameworkException;
import io.gatling.javaapi.core.ScenarioBuilder;
import io.gatling.javaapi.http.HttpProtocolBuilder;
import testdata.TestDataGenerator;

import java.time.Duration;
import java.util.Map;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static io.gatling.javaapi.core.CoreDsl.StringBody;
import static io.gatling.javaapi.core.CoreDsl.jsonPath;
import static io.gatling.javaapi.core.CoreDsl.scenario;
import static io.gatling.javaapi.http.HttpDsl.http;
import static io.gatling.javaapi.http.HttpDsl.status;

/**
 * Shared load-test scenario for the simulations below — reuses this framework's own production
 * code where it would reuse it for a real load target: the {@code /objects} endpoint shape
 * {@code api.clients.ObjectClient} wraps, the actual request POJO ({@code
 * api.models.request.CreateObjectRequest}, serialized via Jackson), and the same unique-data
 * generator ({@code testdata.TestDataGenerator}) the functional API suite uses — so a load test
 * exercises the identical request/response contract already validated functionally, not a
 * hand-rolled JSON string.
 *
 * <p>Targets an embedded WireMock stub (started/stopped by each Simulation's {@code before()}/
 * {@code after()} below — Gatling forks its own JVM per run, so it can't share {@code
 * hooks.WireMockTestInfraHooks}' Cucumber-run instance) rather than the real public
 * api.restful-api.dev sandbox this project's functional API tests use: repeatedly hammering a
 * shared third-party free service with load-test traffic would be irresponsible and could get
 * this project rate-limited. See CONTRIBUTING.md "Performance testing (Gatling)".
 */
final class ObjectApiScenarios {

    static final int WIREMOCK_PORT = Integer.parseInt(ConfigReader.get("gatlingWiremockPort", "8099"));

    private static final String BASE_PATH = "/objects";
    private static final String STUB_OBJECT_ID = "gatling-demo-object";
    private static final String STUB_OBJECT_BODY =
            "{\"id\": \"" + STUB_OBJECT_ID + "\", \"name\": \"Gatling Load Test Object\"}";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ObjectApiScenarios() {
    }

    static WireMockServer startStubbedBackend() {
        WireMockServer server = new WireMockServer(wireMockConfig().port(WIREMOCK_PORT));
        server.start();
        server.stubFor(get(urlPathEqualTo(BASE_PATH))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json").withBody("[]")));
        server.stubFor(post(urlPathEqualTo(BASE_PATH))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody(STUB_OBJECT_BODY)));
        server.stubFor(get(urlPathEqualTo(BASE_PATH + "/" + STUB_OBJECT_ID))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody(STUB_OBJECT_BODY)));
        return server;
    }

    static HttpProtocolBuilder httpProtocol() {
        return http.baseUrl("http://localhost:" + WIREMOCK_PORT)
                .acceptHeader("application/json")
                .contentTypeHeader("application/json");
    }

    /** The same create -> read-by-id round trip {@code api.clients.ObjectClient} wraps functionally. */
    static ScenarioBuilder objectLifecycleScenario() {
        return scenario("Object API lifecycle")
                .exec(http("Get all objects").get(BASE_PATH).check(status().is(200)))
                .pause(Duration.ofMillis(200))
                .exec(session -> session.set("createBody", toJson(newCreateObjectRequest())))
                .exec(http("Create object")
                        .post(BASE_PATH)
                        .body(StringBody(session -> session.getString("createBody")))
                        .check(status().is(200))
                        .check(jsonPath("$.id").exists().saveAs("objectId")))
                .pause(Duration.ofMillis(200))
                .exec(http("Get object by id")
                        .get(session -> BASE_PATH + "/" + session.getString("objectId"))
                        .check(status().is(200)));
    }

    private static CreateObjectRequest newCreateObjectRequest() {
        return CreateObjectRequest.builder()
                .name(TestDataGenerator.uniqueName("Gatling Load Test Object"))
                .data(Map.of("source", "gatling-load-test"))
                .build();
    }

    private static String toJson(CreateObjectRequest request) {
        try {
            return MAPPER.writeValueAsString(request);
        } catch (JsonProcessingException e) {
            throw new FrameworkException("❌ Could not serialize " + request, e);
        }
    }
}
