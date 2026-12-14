package steps;

import com.icegreen.greenmail.util.GreenMailUtil;
import com.icegreen.greenmail.util.ServerSetup;
import config.ConfigReader;
import context.ScenarioContext;
import email.EmailReader;
import email.EmailReader.ReceivedEmail;
import hooks.EmailTestInfraHooks;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.testng.Assert;
import utils.TotpGenerator;

import java.security.SecureRandom;

public class EmailSteps {

    private static final int DEFAULT_TIMEOUT_SECONDS = 10;
    private static final String EMAIL_CONTEXT_KEY = "receivedEmail";
    private static final String TOTP_SECRET_CONTEXT_KEY = "totpSecret";
    private static final String TOTP_CODE_CONTEXT_KEY = "totpCode";

    private final ScenarioContext scenarioContext;

    public EmailSteps(ScenarioContext scenarioContext) {
        this.scenarioContext = scenarioContext;
    }

    // --- Registration + email verification ---

    // Stands in for a real application's backend sending this email on sign-up — this framework
    // has no application of its own to drive, the same reasoning as steps.NoSqlSteps' "Given a
    // document is inserted" standing in for a real app writing to the database.
    @When("a new user registers with email {string}")
    public void aNewUserRegistersWithEmail(String recipient) {
        EmailTestInfraHooks.registerMailbox(recipient);

        String verificationCode = String.format("%06d", new SecureRandom().nextInt(1_000_000));
        String verificationLink = "https://example.test/verify?code=" + verificationCode;
        String body = "Welcome! Please verify your account." + System.lineSeparator()
                + System.lineSeparator() + "Click here: " + verificationLink
                + System.lineSeparator() + System.lineSeparator() + "Or enter this code: " + verificationCode;

        ServerSetup smtp = new ServerSetup(
                Integer.parseInt(ConfigReader.get("smtpPort", "3025")), "localhost", ServerSetup.PROTOCOL_SMTP);
        GreenMailUtil.sendTextEmail(recipient, "no-reply@example.test", "Confirm your account", body, smtp);
    }

    @Then("a confirmation email should arrive for {string} with subject {string}")
    public void aConfirmationEmailShouldArriveForWithSubject(String recipient, String subject) {
        ReceivedEmail email = EmailReader.waitForEmail(
                recipient, EmailTestInfraHooks.TEST_MAILBOX_PASSWORD, subject, DEFAULT_TIMEOUT_SECONDS);
        scenarioContext.set(EMAIL_CONTEXT_KEY, email);
    }

    @Then("the confirmation email's verification link should start with {string}")
    public void theConfirmationEmailsVerificationLinkShouldStartWith(String expectedPrefix) {
        ReceivedEmail email = scenarioContext.get(EMAIL_CONTEXT_KEY, ReceivedEmail.class);
        String link = EmailReader.extractLinks(email.body()).stream().findFirst()
                .orElseThrow(() -> new AssertionError("No link found in email body: " + email.body()));
        Assert.assertTrue(link.startsWith(expectedPrefix),
                "Expected the verification link to start with \"" + expectedPrefix + "\" but was: " + link);
    }

    @Then("the confirmation email's verification code should be a 6-digit number")
    public void theConfirmationEmailsVerificationCodeShouldBeASixDigitNumber() {
        ReceivedEmail email = scenarioContext.get(EMAIL_CONTEXT_KEY, ReceivedEmail.class);
        String code = EmailReader.extractVerificationCode(email.body())
                .orElseThrow(() -> new AssertionError("No 6-digit code found in email body: " + email.body()));
        Assert.assertTrue(code.matches("\\d{6}"), "Expected a 6-digit code but was: " + code);
    }

    // --- 2FA (TOTP) ---

    @Given("a 2FA secret has been provisioned for {string}")
    public void aTwoFaSecretHasBeenProvisionedFor(String recipient) {
        scenarioContext.set(TOTP_SECRET_CONTEXT_KEY, TotpGenerator.generateSecret());
    }

    @When("the current TOTP code is generated for that 2FA secret")
    public void theCurrentTotpCodeIsGeneratedForThatTwoFaSecret() {
        String secret = scenarioContext.get(TOTP_SECRET_CONTEXT_KEY, String.class);
        scenarioContext.set(TOTP_CODE_CONTEXT_KEY, TotpGenerator.currentCode(secret));
    }

    @Then("the generated TOTP code should be valid")
    public void theGeneratedTotpCodeShouldBeValid() {
        String secret = scenarioContext.get(TOTP_SECRET_CONTEXT_KEY, String.class);
        String code = scenarioContext.get(TOTP_CODE_CONTEXT_KEY, String.class);
        Assert.assertTrue(TotpGenerator.isValid(secret, code),
                "Expected TOTP code \"" + code + "\" to be valid for the provisioned secret");
    }
}
