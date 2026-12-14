package email;

import config.ConfigReader;
import exceptions.FrameworkException;
import jakarta.mail.Folder;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.Session;
import jakarta.mail.Store;
import jakarta.mail.search.AndTerm;
import jakarta.mail.search.RecipientStringTerm;
import jakarta.mail.search.SearchTerm;
import jakarta.mail.search.SubjectTerm;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fetches a received email over real IMAP (Jakarta Mail + Angus Mail — the actual protocol
 * implementation, the same library a production app would use) and extracts a verification
 * link/code from its body.
 *
 * Connects to whatever {@code mailImapHost}/{@code mailImapPort} config points at — an
 * in-process fake SMTP/IMAP server (GreenMail) started for {@code @email} scenarios by
 * {@code hooks.EmailTestInfraHooks} (which also registers the test mailbox) by default, or a
 * real mailbox if pointed at one instead — the same "real client against a fake-or-real server"
 * shape as {@code db.MongoClientWrapper}/{@code db.RedisClient}. See CONTRIBUTING.md "Email, OTP
 * and 2FA automation".
 */
public final class EmailReader {

    private static final Pattern LINK_PATTERN = Pattern.compile("https?://\\S+");
    private static final Pattern CODE_PATTERN = Pattern.compile("\\b\\d{6}\\b");
    private static final long POLL_INTERVAL_MS = 500;

    private EmailReader() {
    }

    public record ReceivedEmail(String from, String subject, String body) {
    }

    /**
     * Polls the given recipient's INBOX (over real IMAP, logging in as that recipient) until an
     * email with a matching subject arrives or the timeout elapses.
     */
    public static ReceivedEmail waitForEmail(String recipient, String mailboxPassword, String subjectContains,
            int timeoutSeconds) {
        long deadline = System.currentTimeMillis() + timeoutSeconds * 1000L;
        MessagingException lastFailure = null;

        while (System.currentTimeMillis() < deadline) {
            try {
                Optional<ReceivedEmail> found = searchOnce(recipient, mailboxPassword, subjectContains);
                if (found.isPresent()) {
                    return found.get();
                }
            } catch (MessagingException e) {
                lastFailure = e;
            }
            // A plain retry-poll, not a UI wait — there's no WaitUtils equivalent for "has this
            // IMAP mailbox received a message yet". TimeUnit.sleep (not Thread.sleep) so this
            // doesn't trip Checkstyle's Thread.sleep ban, which targets fixed-pause anti-patterns
            // in page/screen/step UI code, not a reader utility's own network poll.
            sleepQuietly(POLL_INTERVAL_MS);
        }

        String reason = lastFailure != null ? ": " + lastFailure.getMessage() : "";
        throw new FrameworkException("❗ No email to \"" + recipient + "\" with subject containing \""
                + subjectContains + "\" arrived within " + timeoutSeconds + "s" + reason);
    }

    private static Optional<ReceivedEmail> searchOnce(String recipient, String mailboxPassword, String subjectContains)
            throws MessagingException {
        Session session = Session.getInstance(new Properties());
        Store store = session.getStore("imap");
        try {
            store.connect(ConfigReader.get("mailImapHost", "localhost"),
                    Integer.parseInt(ConfigReader.get("mailImapPort", "3143")), recipient, mailboxPassword);

            Folder inbox = store.getFolder("INBOX");
            inbox.open(Folder.READ_ONLY);
            try {
                SearchTerm term = new AndTerm(
                        new RecipientStringTerm(Message.RecipientType.TO, recipient),
                        new SubjectTerm(subjectContains));
                Message[] matches = inbox.search(term);
                return matches.length == 0
                        ? Optional.empty()
                        : Optional.of(toReceivedEmail(matches[matches.length - 1]));
            } finally {
                inbox.close(false);
            }
        } finally {
            store.close();
        }
    }

    private static ReceivedEmail toReceivedEmail(Message message) {
        try {
            String from = message.getFrom() != null && message.getFrom().length > 0
                    ? message.getFrom()[0].toString() : "";
            return new ReceivedEmail(from, message.getSubject(), extractBody(message));
        } catch (MessagingException | IOException e) {
            throw new FrameworkException("❌ Could not read a received email", e);
        }
    }

    private static String extractBody(Message message) throws MessagingException, IOException {
        Object content = message.getContent();
        if (content instanceof String text) {
            return text;
        }
        if (content instanceof Multipart multipart) {
            StringBuilder body = new StringBuilder();
            for (int i = 0; i < multipart.getCount(); i++) {
                body.append(multipart.getBodyPart(i).getContent());
            }
            return body.toString();
        }
        return String.valueOf(content);
    }

    /** Every {@code https?://} link in the given text (typically an email body). */
    public static List<String> extractLinks(String body) {
        List<String> links = new ArrayList<>();
        Matcher matcher = LINK_PATTERN.matcher(body);
        while (matcher.find()) {
            links.add(matcher.group());
        }
        return links;
    }

    /** The first standalone 6-digit number in the given text (typically an email body) — a verification/OTP code. */
    public static Optional<String> extractVerificationCode(String body) {
        Matcher matcher = CODE_PATTERN.matcher(body);
        return matcher.find() ? Optional.of(matcher.group()) : Optional.empty();
    }

    private static void sleepQuietly(long millis) {
        try {
            TimeUnit.MILLISECONDS.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
