package impact;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Test impact analysis: reads a list of changed file paths (one per line, git-style forward
 * slashes, read from stdin) and resolves them to the narrowest Cucumber tag filter that still
 * covers every affected module — see CONTRIBUTING.md "Test impact analysis".
 *
 * <pre>
 * git diff --name-only origin/main...HEAD | mvn -q exec:java -Dexec.mainClass=impact.TestImpactAnalyzer
 * </pre>
 *
 * Prints the resolved filter to stdout (so a pipeline step can capture it directly) and also
 * writes it to {@code target/test-impact-tags.txt}. Two independent sources decide the filter:
 *
 * <ul>
 *   <li>A changed {@code *.feature} file contributes its OWN tags, read straight from the file —
 *       no guessing needed, the file already says what it is.</li>
 *   <li>Any other changed file (production code, step defs, hooks, config) is looked up in
 *       {@code test-impact-map.json}'s path-pattern-to-module-tags map.</li>
 * </ul>
 *
 * Falls back to the full regression filter ({@code not @wip}, the same expression the existing
 * {@code regression} Maven profile already uses) whenever narrowing wouldn't be safe: no changed
 * files were given at all, a change matches one of the map's {@code corePathPatterns} (shared
 * infrastructure too broadly-reaching to scope), or a changed file matches NOTHING in the map —
 * an unrecognised path is exactly the case this should never silently under-test for. When every
 * changed file is purely {@code ignorablePathPatterns} (docs, etc.), returns a sentinel tag that
 * matches no real scenario, so the pipeline genuinely runs nothing for a docs-only change.
 */
public final class TestImpactAnalyzer {

    private static final Logger logger = LogManager.getLogger(TestImpactAnalyzer.class);
    private static final Path MAP_FILE = Path.of("test-impact-map.json");
    private static final Path OUTPUT_FILE = Path.of("target", "test-impact-tags.txt");
    private static final String FULL_REGRESSION_FILTER = "not @wip";
    private static final String NO_TESTS_FILTER = "@tia-no-tests";
    private static final Pattern TAG_LINE = Pattern.compile("^\\s*(@[\\w-]+\\s*)+$");
    private static final Pattern TAG_TOKEN = Pattern.compile("@([\\w-]+)");
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private TestImpactAnalyzer() {
    }

    public static void main(String[] args) throws IOException {
        List<String> changedFiles = readChangedFiles();
        String filter = resolve(changedFiles, loadMapping());

        Files.createDirectories(OUTPUT_FILE.getParent());
        Files.writeString(OUTPUT_FILE, filter, StandardCharsets.UTF_8);
        logger.info("🎯 Test impact analysis: {} changed file(s) -> filter \"{}\" (also written to {}).",
                changedFiles.size(), filter, OUTPUT_FILE);

        // The pipeline captures this exact line, not the log line above — keep it the only
        // thing printed to stdout.
        System.out.println(filter);
    }

    private static List<String> readChangedFiles() throws IOException {
        List<String> files = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String path = line.trim().replace('\\', '/');
                if (!path.isBlank()) {
                    files.add(path);
                }
            }
        }
        return files;
    }

    static String resolve(List<String> changedFiles, Mapping mapping) {
        if (changedFiles.isEmpty()) {
            return FULL_REGRESSION_FILTER;
        }

        Set<String> tags = new LinkedHashSet<>();
        boolean fullRegression = false;
        boolean sawNonIgnorableFile = false;

        for (String file : changedFiles) {
            if (matchesAny(file, mapping.ignorablePathPatterns())) {
                continue;
            }
            sawNonIgnorableFile = true;

            if (file.endsWith(".feature")) {
                Set<String> featureTags = tagsFromFeatureFile(file);
                if (featureTags.isEmpty()) {
                    fullRegression = true;
                } else {
                    tags.addAll(featureTags);
                }
                continue;
            }

            if (matchesAny(file, mapping.corePathPatterns())) {
                fullRegression = true;
                continue;
            }

            Set<String> moduleTags = tagsForModules(file, mapping);
            if (moduleTags.isEmpty()) {
                // Unmapped path — not core, not a feature, not any known module. Could be a
                // brand new package this map hasn't been updated for yet; never guess it's safe
                // to skip.
                fullRegression = true;
            } else {
                tags.addAll(moduleTags);
            }
        }

        if (!sawNonIgnorableFile) {
            return NO_TESTS_FILTER;
        }
        if (fullRegression || tags.isEmpty()) {
            return FULL_REGRESSION_FILTER;
        }
        return "(" + tags.stream().map(tag -> "@" + tag).collect(Collectors.joining(" or ")) + ") and not @wip";
    }

    private static Set<String> tagsFromFeatureFile(String file) {
        Path path = Path.of(file);
        if (!Files.isRegularFile(path)) {
            // Deleted or renamed in this change — can't read its tags, so don't guess.
            return Set.of();
        }
        try {
            Set<String> tags = new LinkedHashSet<>();
            for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
                if (!TAG_LINE.matcher(line).matches()) {
                    continue;
                }
                Matcher tokenMatcher = TAG_TOKEN.matcher(line);
                while (tokenMatcher.find()) {
                    tags.add(tokenMatcher.group(1));
                }
            }
            return tags;
        } catch (IOException e) {
            logger.warn("⚠️ Could not read tags from changed feature file {}: {}", file, e.getMessage());
            return Set.of();
        }
    }

    private static Set<String> tagsForModules(String file, Mapping mapping) {
        Set<String> tags = new LinkedHashSet<>();
        for (Module module : mapping.modules()) {
            if (matchesAny(file, module.pathPatterns())) {
                tags.addAll(module.tags());
            }
        }
        return tags;
    }

    private static boolean matchesAny(String file, List<Pattern> patterns) {
        return patterns.stream().anyMatch(pattern -> pattern.matcher(file).matches());
    }

    private static Mapping loadMapping() throws IOException {
        JsonNode root = OBJECT_MAPPER.readTree(MAP_FILE.toFile());

        List<Module> modules = new ArrayList<>();
        for (JsonNode moduleNode : root.path("modules")) {
            List<String> tags = new ArrayList<>();
            moduleNode.path("tags").forEach(tag -> tags.add(tag.asText()));
            List<Pattern> patterns = toPatterns(moduleNode.path("pathPatterns"));
            modules.add(new Module(tags, patterns));
        }

        return new Mapping(modules, toPatterns(root.path("corePathPatterns")), toPatterns(root.path("ignorablePathPatterns")));
    }

    private static List<Pattern> toPatterns(JsonNode globArray) {
        List<Pattern> patterns = new ArrayList<>();
        globArray.forEach(glob -> patterns.add(globToRegex(glob.asText())));
        return patterns;
    }

    /** Converts a git-style forward-slash glob (`**` across directories, `*`/`?` within one path
     * segment) into a regex — deliberately NOT java.nio.file's glob PathMatcher, which splits on
     * the JVM's platform file separator (backslash on Windows) and so would never match these
     * forward-slash patterns against git diff's own always-forward-slash output on a Windows CI
     * agent. */
    private static Pattern globToRegex(String glob) {
        StringBuilder regex = new StringBuilder();
        int i = 0;
        while (i < glob.length()) {
            char c = glob.charAt(i);
            if (c == '*') {
                if (i + 1 < glob.length() && glob.charAt(i + 1) == '*') {
                    regex.append(".*");
                    i++;
                } else {
                    regex.append("[^/]*");
                }
            } else if (c == '?') {
                regex.append("[^/]");
            } else if ("\\.[]{}()+-^$|".indexOf(c) >= 0) {
                regex.append('\\').append(c);
            } else {
                regex.append(c);
            }
            i++;
        }
        return Pattern.compile(regex.toString());
    }

    record Module(List<String> tags, List<Pattern> pathPatterns) {
    }

    record Mapping(List<Module> modules, List<Pattern> corePathPatterns, List<Pattern> ignorablePathPatterns) {
    }
}
