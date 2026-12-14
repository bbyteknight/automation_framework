package steps;

import api.clients.ObjectClient;
import au.com.dius.pact.consumer.ConsumerPactBuilder;
import au.com.dius.pact.consumer.ConsumerPactRunnerKt;
import au.com.dius.pact.consumer.PactVerificationResult;
import au.com.dius.pact.consumer.model.MockProviderConfig;
import au.com.dius.pact.core.model.PactSpecVersion;
import au.com.dius.pact.core.model.RequestResponsePact;
import context.ScenarioContext;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import org.testng.Assert;

import java.util.Map;

/**
 * Consumer-driven contract test (Pact JVM, framework-agnostic core module — no JUnit5 needed):
 * defines the request/response shape {@code api.clients.ObjectClient} expects from the Objects
 * API, runs it against Pact's own mock server, and asserts the real client call satisfies it —
 * generating a real {@code target/pacts/AutomationFramework-ObjectsApi.json} contract file on
 * success. See CONTRIBUTING.md "Contract testing (Pact)" for how that file is then verified
 * against a provider and published to a Pact Broker.
 */
public class PactConsumerSteps {

    private final ScenarioContext scenarioContext;
    private final ObjectClient objectClient = new ObjectClient();

    public PactConsumerSteps(ScenarioContext scenarioContext) {
        this.scenarioContext = scenarioContext;
    }

    @Given("a consumer contract expects {string} calling {string} for a GET to {string} to return status {int} and body:")
    public void aConsumerContractExpects(String consumerName, String providerName, String path, int status, String body) {
        RequestResponsePact pact = ConsumerPactBuilder
                .consumer(consumerName)
                .hasPactWith(providerName)
                .uponReceiving("a GET to " + path)
                .path(path)
                .method("GET")
                .willRespondWith()
                .status(status)
                .headers(Map.of("Content-Type", "application/json"))
                .body(body)
                .toPact();

        scenarioContext.set("pact", pact);
        scenarioContext.set("pactPath", path);
    }

    @Then("the real object client call matches that contract")
    public void theRealObjectClientCallMatchesThatContract() {
        RequestResponsePact pact = scenarioContext.get("pact", RequestResponsePact.class);
        String path = scenarioContext.get("pactPath", String.class);
        String id = path.substring(path.lastIndexOf('/') + 1);

        MockProviderConfig config = MockProviderConfig.createDefault(PactSpecVersion.V3);

        PactVerificationResult result;
        try {
            result = ConsumerPactRunnerKt.runConsumerTest(pact, config, (mockServer, context) -> {
                System.setProperty("restfulApiBaseUrl", mockServer.getUrl());
                return objectClient.getObjectById(id);
            });
        } finally {
            System.clearProperty("restfulApiBaseUrl");
        }

        Assert.assertTrue(result instanceof PactVerificationResult.Ok,
                "Expected the real client call to satisfy the Pact contract but got: " + result);
    }
}
