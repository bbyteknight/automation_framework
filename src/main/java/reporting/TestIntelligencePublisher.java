package reporting;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import config.ConfigReader;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Manual/pipeline-run entry point, same shape as {@code ai.LlmFailureSummarizer} and
 * {@code security.ZapReportGenerator}: reads this run's {@code target/allure-results/*-result.json}
 * files (the same source {@code reporting.FailureTriageReport} already reads) and pushes quality
 * trend metrics — pass rate, duration, flakiness, per-platform and per-tag breakdowns — to
 * InfluxDB as one data point per run, so Grafana can chart them over time. See CONTRIBUTING.md
 * "Test results dashboard (InfluxDB + Grafana)".
 *
 * <pre>mvn exec:java -Dexec.mainClass=reporting.TestIntelligencePublisher -DinfluxEnabled=true</pre>
 *
 * Deliberately NOT wired into {@code hooks.Hooks}' {@code @AfterAll}: flakiness detection here
 * needs every {@code target/allure-results/*-result.json} file produced by every invocation of
 * {@code mvn test} this run (see {@link #flakyHistoryIds}) — including a rerun via
 * {@code scripts/rerun-failed-tests.sh}, which is a second, separate {@code mvn test} process —
 * so this has to run as its own step afterwards, the same "separate explicit step" pattern as
 * Pact verify / Gatling / the ZAP report.
 *
 * Fails soft (logs and returns, exit code 0) when {@code influxEnabled=false} (the default — see
 * dev.properties) or the push itself fails — a quality-metrics push should never break a build.
 */
public final class TestIntelligencePublisher {

    private static final Logger logger = LogManager.getLogger(TestIntelligencePublisher.class);
    private static final Path RESULTS_DIR = Path.of("target", "allure-results");
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final Set<String> PLATFORM_TAGS = Set.of("web", "android", "ios", "desktop", "api");
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(30);

    private TestIntelligencePublisher() {
    }

    public static void main(String[] args) {
        if (!ConfigReader.get("influxEnabled", "false").equalsIgnoreCase("true")) {
            logger.info("📊 Test intelligence push skipped: influxEnabled=false (see dev.properties).");
            return;
        }

        List<JsonNode> results = readResults();
        if (results.isEmpty()) {
            logger.info("📊 Test intelligence push skipped: no results found in {}.", RESULTS_DIR);
            return;
        }

        RunMetrics overall = RunMetrics.of(results);
        Map<String, RunMetrics> byPlatform = groupByTag(results, PLATFORM_TAGS::contains);
        Map<String, RunMetrics> byTag = groupByTag(results, tag -> true);
        int flakyCount = flakyHistoryIds(results).size();

        String lineProtocol = buildLineProtocol(overall, byPlatform, byTag, flakyCount);
        boolean pushed = pushToInflux(lineProtocol);

        if (pushed) {
            logger.info("📊 Pushed test intelligence metrics to InfluxDB: {} total, {} passed ({}%), "
                            + "{} flaky, across {} platform(s) and {} tag(s).",
                    overall.total, overall.passed, Math.round(overall.passRate() * 100),
                    flakyCount, byPlatform.size(), byTag.size());
        }

        if (ConfigReader.get("dashboardShareEnabled", "false").equalsIgnoreCase("true")) {
            DashboardSharer.share(overall);
        }
    }

    private static List<JsonNode> readResults() {
        List<JsonNode> results = new ArrayList<>();
        if (!Files.isDirectory(RESULTS_DIR)) {
            return results;
        }
        try (DirectoryStream<Path> resultFiles = Files.newDirectoryStream(RESULTS_DIR, "*-result.json")) {
            for (Path resultFile : resultFiles) {
                try {
                    results.add(OBJECT_MAPPER.readTree(resultFile.toFile()));
                } catch (IOException e) {
                    logger.warn("⚠️ Could not read Allure result {}: {}", resultFile, e.getMessage());
                }
            }
        } catch (IOException e) {
            logger.warn("⚠️ Could not scan {} for test intelligence metrics: {}", RESULTS_DIR, e.getMessage());
        }
        return results;
    }

    /** historyIds with more than one distinct status across this run's result files — the same
     * scenario both failed and passed, e.g. once on the first try and once on a rerun via
     * scripts/rerun-failed-tests.sh (both invocations write into the same target/allure-results
     * directory, since neither uses `mvn clean test`). */
    private static Set<String> flakyHistoryIds(List<JsonNode> results) {
        Map<String, Set<String>> statusesByHistoryId = new LinkedHashMap<>();
        for (JsonNode result : results) {
            String historyId = result.path("historyId").asText("");
            String status = result.path("status").asText("");
            if (historyId.isBlank() || status.isBlank()) {
                continue;
            }
            statusesByHistoryId.computeIfAbsent(historyId, id -> new java.util.LinkedHashSet<>()).add(status);
        }
        return statusesByHistoryId.entrySet().stream()
                .filter(entry -> entry.getValue().size() > 1)
                .map(Map.Entry::getKey)
                .collect(java.util.stream.Collectors.toCollection(java.util.LinkedHashSet::new));
    }

    private static Map<String, RunMetrics> groupByTag(List<JsonNode> results, java.util.function.Predicate<String> tagFilter) {
        Map<String, List<JsonNode>> byTag = new LinkedHashMap<>();
        for (JsonNode result : results) {
            for (JsonNode label : result.path("labels")) {
                if (!"tag".equals(label.path("name").asText(""))) {
                    continue;
                }
                String tag = label.path("value").asText("");
                if (!tag.isBlank() && tagFilter.test(tag)) {
                    byTag.computeIfAbsent(tag, t -> new ArrayList<>()).add(result);
                }
            }
        }
        Map<String, RunMetrics> metricsByTag = new LinkedHashMap<>();
        byTag.forEach((tag, taggedResults) -> metricsByTag.put(tag, RunMetrics.of(taggedResults)));
        return metricsByTag;
    }

    private static String buildLineProtocol(RunMetrics overall, Map<String, RunMetrics> byPlatform,
            Map<String, RunMetrics> byTag, int flakyCount) {
        // Shared timestamp for every point in this push, so Grafana can treat them as one run.
        long timestampMs = System.currentTimeMillis();
        StringBuilder lines = new StringBuilder();

        lines.append(runMetricsFields("test_run", "", overall))
                .append(",flaky_count=").append(flakyCount).append('i')
                .append(",flaky_rate=").append(overall.total == 0 ? 0.0 : (double) flakyCount / overall.total)
                .append(' ').append(timestampMs).append('\n');

        byPlatform.forEach((platform, metrics) ->
                lines.append(runMetricsFields("test_platform", ",platform=" + escapeTagValue(platform), metrics))
                        .append(' ').append(timestampMs).append('\n'));
        byTag.forEach((tag, metrics) ->
                lines.append(runMetricsFields("test_tag", ",tag=" + escapeTagValue(tag), metrics))
                        .append(' ').append(timestampMs).append('\n'));

        return lines.toString();
    }

    /** One line-protocol point's measurement+tags+fields, WITHOUT its trailing timestamp —
     * callers append any extra fields (e.g. flaky_count) and the shared timestamp themselves. */
    private static String runMetricsFields(String measurement, String tags, RunMetrics metrics) {
        return measurement + tags
                + " total=" + metrics.total
                + "i,passed=" + metrics.passed
                + "i,failed=" + metrics.failed
                + "i,pass_rate=" + metrics.passRate()
                + ",duration_ms=" + metrics.totalDurationMs + "i";
    }

    private static String escapeTagValue(String value) {
        return value.replace(" ", "\\ ").replace(",", "\\,").replace("=", "\\=");
    }

    private static boolean pushToInflux(String lineProtocol) {
        String url = ConfigReader.get("influxUrl", "http://localhost:8086");
        String org = ConfigReader.get("influxOrg", "automation-framework");
        String bucket = ConfigReader.get("influxBucket", "test-intelligence");
        String token = ConfigReader.get("influxToken", "");

        if (token.isBlank()) {
            logger.warn("⚠️ Test intelligence push skipped: influxToken is not set (see SECRETS.md, INFLUX_TOKEN).");
            return false;
        }

        try {
            String writeUrl = url + "/api/v2/write?org=" + org + "&bucket=" + bucket + "&precision=ms";
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(writeUrl))
                    .timeout(REQUEST_TIMEOUT)
                    .header("Authorization", "Token " + token)
                    .header("Content-Type", "text/plain; charset=utf-8")
                    .POST(HttpRequest.BodyPublishers.ofString(lineProtocol, StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                logger.warn("⚠️ InfluxDB write failed (HTTP {}): {}", response.statusCode(), response.body());
                return false;
            }
            return true;
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            logger.warn("⚠️ Could not push test intelligence metrics to InfluxDB at {}: {}", url, e.getMessage());
            return false;
        }
    }

    /** Pass/fail/duration summary for one run or one platform/tag slice of it. */
    static final class RunMetrics {
        final int total;
        final int passed;
        final int failed;
        final long totalDurationMs;

        private RunMetrics(int total, int passed, int failed, long totalDurationMs) {
            this.total = total;
            this.passed = passed;
            this.failed = failed;
            this.totalDurationMs = totalDurationMs;
        }

        static RunMetrics of(List<JsonNode> results) {
            int total = 0;
            int passed = 0;
            int failed = 0;
            long durationMs = 0;
            for (JsonNode result : results) {
                total++;
                String status = result.path("status").asText("");
                if ("passed".equals(status)) {
                    passed++;
                } else if ("failed".equals(status) || "broken".equals(status)) {
                    failed++;
                }
                durationMs += result.path("stop").asLong(0) - result.path("start").asLong(0);
            }
            return new RunMetrics(total, passed, failed, durationMs);
        }

        double passRate() {
            return total == 0 ? 0.0 : (double) passed / total;
        }
    }
}
