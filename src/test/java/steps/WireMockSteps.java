package steps;

import api.clients.ObjectClient;
import api.models.response.ObjectResponse;
import com.github.tomakehurst.wiremock.WireMockServer;
import context.ScenarioContext;
import hooks.WireMockTestInfraHooks;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.testng.Assert;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;

public class WireMockSteps {

    private final ScenarioContext scenarioContext;
    private final ObjectClient objectClient = new ObjectClient();

    public WireMockSteps(ScenarioContext scenarioContext) {
        this.scenarioContext = scenarioContext;
    }

    // Registers this exact stub at runtime, instead of relying only on the mappings committed
    // under src/test/resources/wiremock/mappings/ (see this feature's other scenario, which
    // relies purely on a committed mapping with no dynamic registration at all).
    @Given("the third-party API stubs a GET to {string} returning status {int} and body:")
    public void theThirdPartyApiStubsAGetToReturningStatusAndBody(String path, int status, String body) {
        WireMockServer wireMockServer = WireMockTestInfraHooks.wireMockServer();
        wireMockServer.stubFor(get(urlPathEqualTo(path))
                .willReturn(aResponse()
                        .withStatus(status)
                        .withHeader("Content-Type", "application/json")
                        .withBody(body)));
    }

    @When("the object with id {string} is requested")
    public void theObjectWithIdIsRequested(String id) {
        scenarioContext.set("stubbedObject", objectClient.getObjectById(id));
    }

    @Then("the stubbed object's {string} field should be {string}")
    public void theStubbedObjectsFieldShouldBe(String field, String expectedValue) {
        ObjectResponse object = scenarioContext.get("stubbedObject", ObjectResponse.class);
        String actualValue = "name".equals(field) ? object.getName() : String.valueOf(object.getData().get(field));
        Assert.assertEquals(actualValue, expectedValue);
    }
}
