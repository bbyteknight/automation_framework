package steps;

import context.ScenarioContext;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import jakarta.jms.JMSException;
import jakarta.jms.Message;
import mq.MessageQueueClient;
import mq.MessageQueueClient.Listener;
import org.awaitility.Awaitility;
import org.testng.Assert;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

public class MessageQueueSteps {

    private static final Duration AWAIT_TIMEOUT = Duration.ofSeconds(10);

    private final ScenarioContext scenarioContext;

    public MessageQueueSteps(ScenarioContext scenarioContext) {
        this.scenarioContext = scenarioContext;
    }

    @Given("the {string} queue is being observed")
    public void theQueueIsBeingObserved(String queueName) {
        listeners().put(queueName, MessageQueueClient.listen(queueName));
    }

    // Stands in for a real application publishing this event as a side effect of the action —
    // this framework has no application of its own to drive, the same reasoning as
    // steps.NoSqlSteps'/steps.EmailSteps' own simulated-action steps.
    @When("the user completes registration with email {string}, publishing to {string}")
    public void theUserCompletesRegistrationWithEmailPublishingTo(String email, String queueName) {
        MessageQueueClient.publish(queueName, "RegistrationCompleted",
                Map.of("eventType", "RegistrationCompleted", "email", email));
    }

    @Then("an event {string} should be published to {string} with field {string} equal to {string}")
    public void anEventShouldBePublishedToWithFieldEqualTo(String eventType, String queueName, String field,
            String expectedValue) {
        Listener listener = listeners().get(queueName);

        Awaitility.await()
                .atMost(AWAIT_TIMEOUT)
                .untilAsserted(() -> {
                    boolean found = listener.received().stream()
                            .anyMatch(message -> matches(message, eventType, field, expectedValue));
                    Assert.assertTrue(found, "Expected an \"" + eventType + "\" event on \"" + queueName + "\" with "
                            + field + "=" + expectedValue + " but none arrived within "
                            + AWAIT_TIMEOUT.getSeconds() + "s");
                });
    }

    private boolean matches(Message message, String eventType, String field, String expectedValue) {
        try {
            return eventType.equals(message.getStringProperty("eventType"))
                    && expectedValue.equals(message.getStringProperty(field));
        } catch (JMSException e) {
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Listener> listeners() {
        if (!scenarioContext.contains(MessageQueueClient.CONTEXT_KEY)) {
            scenarioContext.set(MessageQueueClient.CONTEXT_KEY, new HashMap<String, Listener>());
        }
        return scenarioContext.get(MessageQueueClient.CONTEXT_KEY, Map.class);
    }
}
