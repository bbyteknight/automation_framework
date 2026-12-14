package security;

import config.ConfigReader;
import exceptions.FrameworkException;
import org.awaitility.Awaitility;
import org.zaproxy.clientapi.core.Alert;
import org.zaproxy.clientapi.core.ApiResponse;
import org.zaproxy.clientapi.core.ApiResponseElement;
import org.zaproxy.clientapi.core.ApiResponseList;
import org.zaproxy.clientapi.core.ApiResponseSet;
import org.zaproxy.clientapi.core.ClientApi;
import org.zaproxy.clientapi.core.ClientApiException;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Thin wrapper around OWASP ZAP's official {@link ClientApi} (the real protocol client, not a
 * hand-rolled HTTP call) for driving a real ZAP daemon (see {@code docker-compose-zap.yml}) that
 * UI (utils.DriverFactory) and API (api.specs.RequestSpecFactory) traffic is routed through as a
 * proxy when {@code zapEnabled=true}. ZAP's passive scanner analyzes that proxied traffic
 * automatically as it flows through — nothing here triggers an active scan/spider, since the
 * checklist item is "passive security scans while UI and API tests execute", not an active attack.
 *
 * See CONTRIBUTING.md "Security scanning (OWASP ZAP)".
 */
public final class ZapClient {

    private final ClientApi delegate;

    private ZapClient(ClientApi delegate) {
        this.delegate = delegate;
    }

    public static ZapClient connect() {
        String host = ConfigReader.get("zapHost", "localhost");
        int port = Integer.parseInt(ConfigReader.get("zapPort", "8080"));
        String apiKey = ConfigReader.get("zapApiKey", "");
        return new ZapClient(new ClientApi(host, port, apiKey));
    }

    /** Blocks until ZAP's API responds, or throws once {@code timeout} elapses. */
    public void awaitReachable(Duration timeout) {
        try {
            delegate.waitForSuccessfulConnectionToZap((int) timeout.toSeconds());
        } catch (ClientApiException e) {
            throw new FrameworkException("❌ Could not reach the ZAP daemon (see docker-compose-zap.yml) within "
                    + timeout.toSeconds() + "s", e);
        }
    }

    /** Blocks until ZAP's passive-scan queue is empty (every proxied request/response pair has
     * been analyzed), or throws once {@code timeout} elapses. */
    public void awaitPassiveScanCompletion(Duration timeout) {
        Awaitility.await("ZAP passive scan queue to drain")
                .atMost(timeout)
                .pollInterval(Duration.ofSeconds(1))
                .until(() -> recordsToScan() == 0);
    }

    private int recordsToScan() {
        try {
            ApiResponseElement response = (ApiResponseElement) delegate.pscan.recordsToScan();
            return Integer.parseInt(response.getValue());
        } catch (ClientApiException e) {
            throw new FrameworkException("❌ Could not query ZAP's passive scan queue", e);
        }
    }

    /** All alerts ZAP's passive scanner has raised so far, across every site it saw proxied traffic for. */
    public List<Alert> allAlerts() {
        try {
            ApiResponseList response = (ApiResponseList) delegate.core.alerts("", "", "", "");
            List<Alert> alerts = new ArrayList<>();
            for (ApiResponse item : response.getItems()) {
                alerts.add(new Alert((ApiResponseSet) item));
            }
            return alerts;
        } catch (ClientApiException e) {
            throw new FrameworkException("❌ Could not fetch ZAP alerts", e);
        }
    }

    public List<Alert> alertsAtRisk(Alert.Risk risk) {
        return allAlerts().stream().filter(alert -> alert.getRisk() == risk).toList();
    }

    /** Writes ZAP's own HTML report (every alert raised so far, same report a human would
     * generate from the desktop UI) to {@code outputFile}, creating parent directories as needed. */
    public void generateHtmlReport(Path outputFile) {
        try {
            Files.createDirectories(outputFile.getParent());
            Files.write(outputFile, delegate.core.htmlreport());
        } catch (ClientApiException e) {
            throw new FrameworkException("❌ Could not generate the ZAP HTML report", e);
        } catch (IOException e) {
            throw new UncheckedIOException("❌ Could not write the ZAP HTML report to " + outputFile, e);
        }
    }
}
