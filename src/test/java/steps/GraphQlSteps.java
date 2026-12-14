package steps;

import api.clients.GraphQlClient;
import context.ScenarioContext;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.response.Response;
import org.testng.Assert;

public class GraphQlSteps {

    private final ScenarioContext scenarioContext;
    private final GraphQlClient graphQlClient = new GraphQlClient();

    public GraphQlSteps(ScenarioContext scenarioContext) {
        this.scenarioContext = scenarioContext;
    }

    @When("a GraphQL query for country {string} requesting {string} and {string} is executed")
    public void aGraphQlQueryForCountryRequestingAndIsExecuted(String code, String field1, String field2) {
        String query = String.format("{ country(code: \"%s\") { %s %s } }", code, field1, field2);
        scenarioContext.set("graphQlResponse", graphQlClient.query(query));
    }

    @Then("the GraphQL response's {string} field for the country should be {string}")
    public void theGraphQlResponsesFieldForTheCountryShouldBe(String field, String expectedValue) {
        Response response = scenarioContext.get("graphQlResponse", Response.class);
        String actual = response.jsonPath().getString("data.country." + field);
        Assert.assertEquals(actual, expectedValue);
    }
}
