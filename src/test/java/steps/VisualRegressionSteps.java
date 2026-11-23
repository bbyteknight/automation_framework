package steps;

import context.ScenarioContext;
import io.cucumber.datatable.DataTable;
import io.cucumber.java.en.Then;
import org.openqa.selenium.By;
import org.openqa.selenium.WebElement;
import org.testng.Assert;
import utils.DriverFactory;
import utils.VisualRegressionChecker;
import utils.VisualRegressionChecker.ComparisonResult;

import java.util.ArrayList;
import java.util.List;

public class VisualRegressionSteps {

    private final ScenarioContext scenarioContext;

    public VisualRegressionSteps(ScenarioContext scenarioContext) {
        this.scenarioContext = scenarioContext;
    }

    @Then("the page should match its visual baseline {string}")
    public void thePageShouldMatchItsVisualBaseline(String baselineName) {
        assertMatches(baselineName, null, List.of());
    }

    @Then("the page should match its visual baseline {string} ignoring:")
    public void thePageShouldMatchItsVisualBaselineIgnoring(String baselineName, DataTable ignoredSelectors) {
        assertMatches(baselineName, null, ignoredSelectors.asList(String.class));
    }

    // Takes a raw CSS selector rather than a page-object reference deliberately — like
    // steps.NetworkMockSteps' "the user visits <url>", this is a generic, reusable utility step
    // meant to work against any page without coupling to a specific page object.
    @Then("the {string} element should match its visual baseline {string}")
    public void theElementShouldMatchItsVisualBaseline(String selector, String baselineName) {
        assertMatches(baselineName, findElement(selector), List.of());
    }

    @Then("the {string} element should match its visual baseline {string} ignoring:")
    public void theElementShouldMatchItsVisualBaselineIgnoring(String selector, String baselineName,
            DataTable ignoredSelectors) {
        assertMatches(baselineName, findElement(selector), ignoredSelectors.asList(String.class));
    }

    private WebElement findElement(String selector) {
        return DriverFactory.getDriver().findElement(By.cssSelector(selector));
    }

    private void assertMatches(String baselineName, WebElement element, List<String> ignoredSelectors) {
        ComparisonResult result = VisualRegressionChecker.compare(
                DriverFactory.getDriver(), baselineName, element, ignoredSelectors);
        recordResult(result);

        if (result.baselineCreated()) {
            // Nothing to compare against yet (or updateVisualBaselines=true) — not a failure,
            // but the new/updated baseline still needs a human to review and commit it.
            return;
        }

        Assert.assertTrue(result.matched(),
                "Visual baseline \"" + baselineName + "\" did not match — " + result.diffSize()
                        + " differing pixel(s). See the \"Visual Regression\" Allure attachment for the"
                        + " baseline/actual/diff images, or " + result.diffFile() + " on disk.");
    }

    @SuppressWarnings("unchecked")
    private void recordResult(ComparisonResult result) {
        List<ComparisonResult> results = scenarioContext.contains(VisualRegressionChecker.CONTEXT_KEY)
                ? (List<ComparisonResult>) scenarioContext.get(VisualRegressionChecker.CONTEXT_KEY)
                : new ArrayList<>();
        results.add(result);
        scenarioContext.set(VisualRegressionChecker.CONTEXT_KEY, results);
    }
}
