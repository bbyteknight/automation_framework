package steps;

import com.deque.html.axecore.results.Results;
import com.deque.html.axecore.results.Rule;
import context.ScenarioContext;
import io.cucumber.java.en.Then;
import org.testng.Assert;
import utils.AccessibilityChecker;
import utils.DriverFactory;

import java.util.List;

public class AccessibilitySteps {

    private final ScenarioContext scenarioContext;

    public AccessibilitySteps(ScenarioContext scenarioContext) {
        this.scenarioContext = scenarioContext;
    }

    @Then("the page should have no critical accessibility violations")
    public void thePageShouldHaveNoCriticalAccessibilityViolations() {
        Results results = AccessibilityChecker.scan(DriverFactory.getDriver());
        // Stashed regardless of outcome — hooks.Hooks attaches the full report to Allure for
        // any @a11y scenario that reached this step, pass or fail.
        scenarioContext.set(AccessibilityChecker.CONTEXT_KEY, results);

        List<Rule> failingViolations = AccessibilityChecker.failingViolations(results);
        Assert.assertTrue(failingViolations.isEmpty(),
                "Expected no critical/serious accessibility violations but found:" + System.lineSeparator()
                        + AccessibilityChecker.summarize(failingViolations));
    }
}
