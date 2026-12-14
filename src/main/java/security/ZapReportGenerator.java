package security;

import config.ConfigReader;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.zaproxy.clientapi.core.Alert;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

/**
 * Manual/pipeline-run entry point, same shape as {@code ai.LlmFailureSummarizer}: generates
 * {@code target/zap-report.html} from whatever OWASP ZAP's passive scanner collected during the
 * regression run (see CONTRIBUTING.md "Security scanning (OWASP ZAP)"), then enforces this
 * card's fail criteria — any High-risk alert fails the build:
 *
 * <pre>mvn exec:java -Dexec.mainClass=security.ZapReportGenerator -DzapEnabled=true</pre>
 *
 * Deliberately NOT wired into hooks.Hooks or a Cucumber {@code @AfterAll}: Surefire here runs
 * with {@code testFailureIgnore=true} (see pom.xml), so a thrown exception from a Cucumber hook
 * would not reliably fail {@code mvn test} / the pipeline. Run as its own explicit step instead —
 * the same "separate explicit step" pattern as Pact's {@code -Ppact-verify} and Gatling's
 * {@code gatling:test} — so this step's own exit code is the real pass/fail gate. Run AFTER the
 * full regression suite, so every scenario's proxied traffic has been passively scanned by the
 * time the report/fail-check runs, not just whichever scenario happened to run first.
 *
 * Fails soft (logs and exits 0) when {@code zapEnabled=false} (the default — see dev.properties),
 * so this step is a no-op on a local run or any pipeline stage that hasn't started the ZAP
 * container (docker-compose-zap.yml).
 */
public final class ZapReportGenerator {

    private static final Logger logger = LogManager.getLogger(ZapReportGenerator.class);
    private static final Path REPORT_OUTPUT = Path.of("target", "zap-report.html");
    private static final Duration ZAP_REACHABLE_TIMEOUT = Duration.ofSeconds(30);
    private static final Duration PASSIVE_SCAN_TIMEOUT = Duration.ofMinutes(5);

    private ZapReportGenerator() {
    }

    public static void main(String[] args) {
        if (!ConfigReader.get("zapEnabled", "false").equalsIgnoreCase("true")) {
            logger.info("🛡️ ZAP security report skipped: zapEnabled=false (see dev.properties).");
            return;
        }

        ZapClient zapClient = ZapClient.connect();
        zapClient.awaitReachable(ZAP_REACHABLE_TIMEOUT);
        logger.info("🛡️ Connected to ZAP — waiting for the passive scan queue to drain...");
        zapClient.awaitPassiveScanCompletion(PASSIVE_SCAN_TIMEOUT);

        zapClient.generateHtmlReport(REPORT_OUTPUT);
        logger.info("🛡️ ZAP security report written to {}", REPORT_OUTPUT);

        List<Alert> allAlerts = zapClient.allAlerts();
        List<Alert> highRiskAlerts = allAlerts.stream().filter(alert -> alert.getRisk() == Alert.Risk.High).toList();
        logger.info("🛡️ ZAP passive scan found {} alert(s) total, {} at High risk.",
                allAlerts.size(), highRiskAlerts.size());

        int maxAllowedHighRiskAlerts = Integer.parseInt(ConfigReader.get("zapMaxAllowedHighRiskAlerts", "0"));
        if (highRiskAlerts.size() > maxAllowedHighRiskAlerts) {
            highRiskAlerts.forEach(alert -> logger.error("🔴 High-risk alert: {} — {} ({})",
                    alert.getName(), alert.getUrl(), alert.getDescription()));
            // exec-maven-plugin's "java" goal runs in-process but intercepts System.exit() and
            // turns it into a build failure with this same exit code, rather than killing the
            // Maven JVM — see https://www.mojohaus.org/exec-maven-plugin/java-mojo.html.
            System.exit(1);
        }
    }
}
