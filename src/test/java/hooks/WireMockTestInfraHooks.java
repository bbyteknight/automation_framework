package hooks;

import com.github.tomakehurst.wiremock.WireMockServer;
import config.ConfigReader;
import io.cucumber.java.After;
import io.cucumber.java.AfterAll;
import io.cucumber.java.Before;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;

/**
 * Self-contained service-virtualization test infrastructure for {@code @wiremock} scenarios:
 * starts an embedded WireMock server loaded from this repo's committed stub mappings
 * ({@code src/test/resources/wiremock/mappings/}) — no external process required for local dev.
 * {@code docker-compose-wiremock.yml} runs the exact same mapping files as a genuinely
 * standalone Docker container for a shared instance instead (point {@code wiremockUrl} at it).
 *
 * When {@code thirdPartyApiMode=mock} (the default for these scenarios — see dev.properties),
 * this also redirects {@code restfulApiBaseUrl} at the running WireMock server via a system
 * property, so {@code api.clients.ObjectClient} (which already re-reads that config on every
 * call) talks to the stub with zero code changes. Set {@code thirdPartyApiMode=real} to run the
 * exact same scenarios against the live third-party API instead. See CONTRIBUTING.md "Service
 * virtualization (WireMock)".
 */
public class WireMockTestInfraHooks {

    private static final Logger logger = LogManager.getLogger(WireMockTestInfraHooks.class);
    private static final String MAPPINGS_DIRECTORY = "src/test/resources/wiremock";

    private static volatile WireMockServer wireMockServer;

    @Before("@wiremock")
    public synchronized void startEmbeddedServerIfNeeded() {
        if (wireMockServer != null) {
            return;
        }
        int port = Integer.parseInt(ConfigReader.get("wiremockPort", "8089"));
        wireMockServer = new WireMockServer(wireMockConfig().port(port).usingFilesUnderDirectory(MAPPINGS_DIRECTORY));
        wireMockServer.start();

        String mode = ConfigReader.get("thirdPartyApiMode", "mock");
        if ("mock".equalsIgnoreCase(mode)) {
            System.setProperty("restfulApiBaseUrl", wireMockServer.baseUrl());
        }

        logger.info("🧩 Embedded WireMock server started [{}] (thirdPartyApiMode={}).", wireMockServer.baseUrl(), mode);
    }

    /** Resets any stub a scenario registered dynamically (steps.WireMockSteps), while reloading
     * the committed mapping files — so the next @wiremock scenario starts from the same
     * committed baseline, not whatever the previous scenario added. */
    @After("@wiremock")
    public void resetToCommittedMappings() {
        if (wireMockServer != null) {
            wireMockServer.resetToDefaultMappings();
        }
    }

    public static WireMockServer wireMockServer() {
        return wireMockServer;
    }

    @AfterAll
    public static void stopEmbeddedServer() {
        if (wireMockServer != null) {
            wireMockServer.stop();
            wireMockServer = null;
            logger.info("🔌 Embedded WireMock server stopped.");
        }
    }
}
