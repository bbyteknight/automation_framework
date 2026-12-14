package steps;

import context.ScenarioContext;
import grpc.GrpcClient;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.testng.Assert;

public class GrpcSteps {

    private final ScenarioContext scenarioContext;

    public GrpcSteps(ScenarioContext scenarioContext) {
        this.scenarioContext = scenarioContext;
    }

    @When("a gRPC SayHello call is made with name {string}")
    public void aGrpcSayHelloCallIsMadeWithName(String name) {
        try (GrpcClient grpcClient = new GrpcClient()) {
            scenarioContext.set("grpcGreeting", grpcClient.sayHello(name));
        }
    }

    @Then("the gRPC greeting should be {string}")
    public void theGrpcGreetingShouldBe(String expectedGreeting) {
        Assert.assertEquals(scenarioContext.get("grpcGreeting", String.class), expectedGreeting);
    }
}
