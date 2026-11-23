package utils;

import com.deque.html.axecore.results.Results;
import com.deque.html.axecore.results.Rule;
import com.deque.html.axecore.selenium.AxeBuilder;
import com.deque.html.axecore.selenium.AxeReporter;
import config.ConfigReader;
import org.openqa.selenium.WebDriver;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Runs an axe-core accessibility scan against the current page and filters the result down to
 * violations at or above the impact levels this project treats as build-relevant (critical and
 * serious by default — see a11yFailImpacts in dev.properties). Rule set scanned is configurable
 * via a11yTags (axe-core's own tag names, e.g. "wcag2a", "wcag21aa", "best-practice").
 *
 * Stateless — unlike JsErrorMonitor/NetworkPerformanceMonitor this isn't attached for every @web
 * scenario. steps.AccessibilitySteps calls it on demand from the "the page should have no
 * critical accessibility violations" step (@a11y scenarios only), and hooks.Hooks attaches the
 * full report to Allure afterwards via CONTEXT_KEY.
 */
public final class AccessibilityChecker {

    public static final String CONTEXT_KEY = "axeResults";

    private AccessibilityChecker() {
    }

    public static Results scan(WebDriver driver) {
        List<String> tags = Arrays.asList(
                ConfigReader.get("a11yTags", "wcag2a,wcag2aa,wcag21aa,best-practice").split(","));
        return new AxeBuilder().withTags(tags).analyze(driver);
    }

    /** Violations at or above the configured fail-worthy impact levels (default: critical, serious). */
    public static List<Rule> failingViolations(Results results) {
        Set<String> failImpacts = Arrays.stream(ConfigReader.get("a11yFailImpacts", "critical,serious").split(","))
                .map(String::trim)
                .map(String::toLowerCase)
                .collect(Collectors.toSet());

        return results.getViolations().stream()
                .filter(rule -> failImpacts.contains(String.valueOf(rule.getImpact()).toLowerCase()))
                .collect(Collectors.toList());
    }

    /** Full axe-core JSON report (every violation, not just the fail-worthy ones) for the Allure attachment. */
    public static String jsonReport(Results results) {
        return AxeReporter.serialize(results);
    }

    /** One line per violation: impact, rule id, help text, element count, and the help URL. */
    public static String summarize(List<Rule> violations) {
        if (violations.isEmpty()) {
            return "No accessibility violations at the configured impact level(s).";
        }

        StringBuilder summary = new StringBuilder();
        for (Rule violation : violations) {
            summary.append("[").append(violation.getImpact()).append("] ")
                    .append(violation.getId()).append(" — ").append(violation.getHelp())
                    .append(" (").append(violation.getNodes().size()).append(" element(s)) ")
                    .append(violation.getHelpUrl()).append(System.lineSeparator());
        }
        return summary.toString();
    }
}
