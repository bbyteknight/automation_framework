package reporting;

import config.ConfigReader;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * The toggle-able "share the dashboard with the team/stakeholders" mechanism this card's
 * checklist asks for — disabled by default ({@code dashboardShareEnabled=false}, see
 * dev.properties), so nothing is actually sent to anyone until a team explicitly turns it on by
 * setting {@code dashboardShareEnabled=true} and {@code DASHBOARD_SHARE_WEBHOOK_URL} (a secret —
 * see SECRETS.md). When enabled, posts a one-line, Slack-incoming-webhook-compatible JSON message
 * (also understood by Microsoft Teams' "Incoming Webhook" connector) linking to the Grafana
 * dashboard after every metrics push — see CONTRIBUTING.md "Test results dashboard (InfluxDB +
 * Grafana)". Fails soft: a webhook outage never breaks a build.
 */
final class DashboardSharer {

    private static final Logger logger = LogManager.getLogger(DashboardSharer.class);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(15);

    private DashboardSharer() {
    }

    static void share(TestIntelligencePublisher.RunMetrics overall) {
        String webhookUrl = ConfigReader.get("dashboardShareWebhookUrl", "");
        if (webhookUrl.isBlank()) {
            logger.info("📊 Dashboard share skipped: dashboardShareEnabled=true but "
                    + "DASHBOARD_SHARE_WEBHOOK_URL is not set (see SECRETS.md).");
            return;
        }

        String dashboardUrl = ConfigReader.get("dashboardUrl", "http://localhost:3000/d/test-intelligence");
        String text = String.format(
                "📊 Test Intelligence dashboard updated — %d/%d passed (%d%%). %s",
                overall.passed, overall.total, Math.round(overall.passRate() * 100), dashboardUrl);

        try {
            String body = "{\"text\":\"" + text.replace("\"", "\\\"") + "\"}";
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(webhookUrl))
                    .timeout(REQUEST_TIMEOUT)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                logger.warn("⚠️ Dashboard share webhook call failed (HTTP {}): {}", response.statusCode(), response.body());
            } else {
                logger.info("📊 Dashboard share posted: {}", dashboardUrl);
            }
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            logger.warn("⚠️ Could not post dashboard share webhook: {}", e.getMessage());
        }
    }
}
