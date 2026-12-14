package hooks;

import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetup;
import config.ConfigReader;
import io.cucumber.java.AfterAll;
import io.cucumber.java.Before;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Self-contained email test infrastructure for {@code @email} scenarios: starts an in-process,
 * pure-Java fake SMTP/IMAP server (GreenMail) — no native binary, no docker — and points
 * {@code email.EmailReader} at it via system properties, the same "zero setup on dev" idea as
 * {@code hooks.NoSqlTestInfraHooks}' embedded fake MongoDB/Redis. A real environment would point
 * {@code mailImapHost}/{@code mailImapPort} at a real mailbox via config instead — see
 * CONTRIBUTING.md "Email, OTP and 2FA automation".
 */
public class EmailTestInfraHooks {

    private static final Logger logger = LogManager.getLogger(EmailTestInfraHooks.class);

    /** Fixed test-only password for every mailbox this hook registers — not a real secret, it
     * only authenticates against this in-memory fake server for the lifetime of this JVM. */
    public static final String TEST_MAILBOX_PASSWORD = "Test@12345";

    private static volatile GreenMail greenMail;

    @Before("@email")
    public synchronized void startEmbeddedServerIfNeeded() {
        if (greenMail != null) {
            return;
        }
        int smtpPort = Integer.parseInt(ConfigReader.get("smtpPort", "3025"));
        int imapPort = Integer.parseInt(ConfigReader.get("mailImapPort", "3143"));

        greenMail = new GreenMail(new ServerSetup[] {
                new ServerSetup(smtpPort, "localhost", ServerSetup.PROTOCOL_SMTP),
                new ServerSetup(imapPort, "localhost", ServerSetup.PROTOCOL_IMAP),
        });
        greenMail.start();

        System.setProperty("smtpHost", "localhost");
        System.setProperty("smtpPort", String.valueOf(smtpPort));
        System.setProperty("mailImapHost", "localhost");
        System.setProperty("mailImapPort", String.valueOf(imapPort));

        logger.info("📧 Embedded fake SMTP/IMAP server (GreenMail) started [smtp localhost:{}, imap localhost:{}].",
                smtpPort, imapPort);
    }

    /**
     * Registers a mailbox so {@code recipient} can both receive mail and log in over IMAP as
     * itself (GreenMail requires a registered user/password for IMAP auth, even though it
     * accepts SMTP mail for any address) — called by the step that simulates "the app sends a
     * registration email", mirroring how steps.NoSqlSteps' "Given a document is inserted" step
     * stands in for a real app writing to the database.
     */
    public static void registerMailbox(String recipient) {
        greenMail.setUser(recipient, recipient, TEST_MAILBOX_PASSWORD);
    }

    public static GreenMail greenMail() {
        return greenMail;
    }

    @AfterAll
    public static void stopEmbeddedServer() {
        if (greenMail != null) {
            greenMail.stop();
            greenMail = null;
            logger.info("🔌 Embedded fake SMTP/IMAP server (GreenMail) stopped.");
        }
    }
}
