package hooks;

import config.ConfigReader;
import io.cucumber.java.BeforeAll;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import security.ZapClient;

import java.time.Duration;

/**
 * Fast readiness check for {@code zapEnabled=true} runs: fails the suite immediately with a
 * clear message if the ZAP daemon (docker-compose-zap.yml) isn't actually reachable, rather than
 * letting every @web/@api scenario fail one-by-one with an opaque "proxy connection refused".
 *
 * Unlike every other *TestInfraHooks class in this project, this does NOT start/stop an embedded
 * fake — there's no pure-Java embeddable OWASP ZAP, so this card genuinely needs the real Docker
 * container (per its own checklist: "Run ZAP in Docker as a proxy"). The report
 * generation/fail-criteria check happens later, as a separate explicit step
 * (security.ZapReportGenerator) — see CONTRIBUTING.md "Security scanning (OWASP ZAP)".
 */
public class ZapTestInfraHooks {

    private static final Logger logger = LogManager.getLogger(ZapTestInfraHooks.class);
    private static final Duration ZAP_REACHABLE_TIMEOUT = Duration.ofSeconds(30);

    @BeforeAll
    public static void verifyZapReachableIfEnabled() {
        if (!ConfigReader.get("zapEnabled", "false").equalsIgnoreCase("true")) {
            return;
        }
        ZapClient.connect().awaitReachable(ZAP_REACHABLE_TIMEOUT);
        logger.info("🛡️ ZAP daemon reachable at {}:{} — browser/API traffic will be proxied through it this run.",
                ConfigReader.get("zapHost", "localhost"), ConfigReader.get("zapPort", "8080"));
    }
}
