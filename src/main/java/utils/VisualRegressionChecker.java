package utils;

import config.ConfigReader;
import exceptions.FrameworkException;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import ru.yandex.qatools.ashot.AShot;
import ru.yandex.qatools.ashot.Screenshot;
import ru.yandex.qatools.ashot.comparison.ImageDiff;
import ru.yandex.qatools.ashot.comparison.ImageDiffer;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Page/element screenshot comparison against a committed baseline image, using AShot (open
 * source — chosen over a paid Applitools/Percy-style service, see CONTRIBUTING.md "Visual
 * regression testing (AShot)") for the screenshot + pixel diff itself.
 *
 * Baseline storage and approval process: baselines live at
 * {@code src/test/resources/visual-baselines/<name>.png} — committed to git like any other test
 * fixture, so a new/changed baseline is reviewed and approved the same way as any other code
 * change: as a diff in a pull request. A baseline that doesn't exist yet is created
 * automatically on first run (nothing to compare against); to intentionally replace an existing
 * one after a real UI change, re-run with {@code updateVisualBaselines=true} (see
 * dev.properties), then review and commit the changed PNG(s) under
 * {@code src/test/resources/visual-baselines/} like any other change.
 *
 * Actual/diff images for a failed comparison are written under
 * {@code target/visual-results/} (build output, gitignored via the existing {@code target/}
 * rule) and attached to Allure by {@code hooks.Hooks#attachVisualRegressionReport}
 * (@After("@visual")).
 */
public final class VisualRegressionChecker {

    /** ScenarioContext key steps.VisualRegressionSteps stashes a List&lt;ComparisonResult&gt; under,
     * for hooks.Hooks#attachVisualRegressionReport to read back and attach to Allure. */
    public static final String CONTEXT_KEY = "visualRegressionResults";

    private static final Logger logger = LogManager.getLogger(VisualRegressionChecker.class);
    private static final Path BASELINE_DIR = Path.of("src", "test", "resources", "visual-baselines");
    private static final Path RESULTS_DIR = Path.of("target", "visual-results");

    private VisualRegressionChecker() {
    }

    /**
     * @param baselineCreated true when there was no existing baseline (or updateVisualBaselines=true)
     *                        and the current screenshot was written as the new baseline instead of compared
     * @param matched         true when there was no diff (or baselineCreated — nothing to compare yet)
     * @param diffSize        pixel count AShot's ImageDiffer flagged as different; 0 when baselineCreated
     * @param baselineFile    the baseline PNG this comparison ran against (or just wrote)
     * @param actualFile      the current run's screenshot, written under target/visual-results/ (null when baselineCreated)
     * @param diffFile        the marked-up diff image, written under target/visual-results/ (null unless matched is false)
     */
    public record ComparisonResult(String name, boolean baselineCreated, boolean matched, int diffSize,
            Path baselineFile, Path actualFile, Path diffFile) {
    }

    public static ComparisonResult compare(WebDriver driver, String baselineName, WebElement element,
            List<String> ignoredSelectors) {
        AShot aShot = new AShot();
        ignoredSelectors.forEach(selector -> aShot.addIgnoredElement(By.cssSelector(selector)));

        Screenshot actualScreenshot = element != null
                ? aShot.takeScreenshot(driver, element)
                : aShot.takeScreenshot(driver);
        BufferedImage actualImage = actualScreenshot.getImage();

        Path baselineFile = BASELINE_DIR.resolve(baselineName + ".png");
        boolean updateBaselines = ConfigReader.get("updateVisualBaselines", "false").equalsIgnoreCase("true");

        if (updateBaselines || !Files.exists(baselineFile)) {
            writeImage(actualImage, baselineFile);
            logger.warn("📸 Visual baseline {} for \"{}\" at {} — review and commit it.",
                    updateBaselines ? "updated" : "created (none existed yet)", baselineName, baselineFile);
            return new ComparisonResult(baselineName, true, true, 0, baselineFile, null, null);
        }

        // Must diff Screenshot objects, not raw BufferedImages: ImageDiffer.makeDiff(Screenshot,
        // Screenshot) is the overload that actually consults Screenshot#getIgnoredAreas() — the
        // (BufferedImage, BufferedImage) overload silently ignores it, which would make every
        // addIgnoredElement()/ignoring: region above a no-op. The on-disk baseline PNG has no
        // coordinate metadata of its own, so it's wrapped fresh here and given the SAME ignored
        // areas AShot just resolved against the live page for actualScreenshot — correct as
        // long as the ignored region sits in the same place in both (i.e. nothing *outside* it
        // has changed, which is exactly the invariant this comparison is meant to verify).
        Screenshot baselineScreenshot = new Screenshot(readImage(baselineFile));
        baselineScreenshot.setIgnoredAreas(actualScreenshot.getIgnoredAreas());
        ImageDiff diff = new ImageDiffer().makeDiff(baselineScreenshot, actualScreenshot);

        Path actualFile = RESULTS_DIR.resolve(baselineName + "-actual.png");
        writeImage(actualImage, actualFile);

        int diffThreshold = Integer.parseInt(ConfigReader.get("visualDiffThreshold", "0"));
        boolean matched = diff.getDiffSize() <= diffThreshold;

        Path diffFile = null;
        if (!matched) {
            diffFile = RESULTS_DIR.resolve(baselineName + "-diff.png");
            writeImage(diff.getMarkedImage(), diffFile);
        }

        return new ComparisonResult(baselineName, false, matched, diff.getDiffSize(), baselineFile, actualFile, diffFile);
    }

    private static BufferedImage readImage(Path path) {
        try {
            return ImageIO.read(path.toFile());
        } catch (IOException e) {
            throw new FrameworkException("❌ Could not read visual baseline: " + path, e);
        }
    }

    private static void writeImage(BufferedImage image, Path path) {
        try {
            Files.createDirectories(path.getParent());
            ImageIO.write(image, "png", path.toFile());
        } catch (IOException e) {
            throw new FrameworkException("❌ Could not write visual regression image: " + path, e);
        }
    }
}
