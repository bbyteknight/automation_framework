package ssh;

import config.ConfigReader;
import exceptions.FrameworkException;
import net.schmizz.sshj.connection.channel.direct.Session;
import net.schmizz.sshj.transport.verification.PromiscuousVerifier;
import net.schmizz.sshj.userauth.keyprovider.KeyProvider;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

import static net.schmizz.sshj.common.IOUtils.readFully;

/**
 * Real SSH client (SSHJ — the actual protocol implementation, the same library a production
 * tool would use) against whatever {@code sshHost}/{@code sshPort} config points at — an
 * in-process embedded SSH server, started for {@code @ssh} scenarios by
 * {@code hooks.SshTestInfraHooks}, by default, or a real server if pointed at one instead — the
 * same "real client against a fake-or-real server" shape as {@code db.MongoClientWrapper}/
 * {@code email.EmailReader}. See CONTRIBUTING.md "SSH and server utilities".
 *
 * <p>Host key verification is intentionally promiscuous (accepts any host key) — this framework
 * targets short-lived, config-selected test/dev hosts, not a fixed fleet worth pinning known_hosts
 * entries for. A production-grade deployment tool would use {@link
 * net.schmizz.sshj.transport.verification.OpenSSHKnownHosts} instead.
 *
 * <p>Authenticates with a private key ({@code sshPrivateKeyPath} config, optionally protected by
 * the {@code sshPrivateKeyPassphrase} secret) when a key path is configured, otherwise with the
 * {@code sshPassword} secret — never with credentials committed to this repo, the same "secrets
 * only via ConfigReader's env/.env resolution" rule as every other credential here (see
 * SECRETS.md).
 */
public final class SshClient implements AutoCloseable {

    /** ScenarioContext key steps.SshSteps stashes its open connection under. */
    public static final String CONTEXT_KEY = "sshClient";

    private static final int EXEC_TIMEOUT_SECONDS = 10;

    private final net.schmizz.sshj.SSHClient delegate;

    private SshClient(net.schmizz.sshj.SSHClient delegate) {
        this.delegate = delegate;
    }

    /** Connects and authenticates against {@code sshHost}/{@code sshPort}/{@code sshUsername}
     * config, using a private key if {@code sshPrivateKeyPath} is set, otherwise a password. */
    public static SshClient connect() {
        net.schmizz.sshj.SSHClient client = new net.schmizz.sshj.SSHClient();
        try {
            client.addHostKeyVerifier(new PromiscuousVerifier());
            client.connect(ConfigReader.get("sshHost", "localhost"),
                    Integer.parseInt(ConfigReader.get("sshPort", "2222")));

            String username = ConfigReader.get("sshUsername");
            String privateKeyPath = ConfigReader.get("sshPrivateKeyPath", "");
            if (privateKeyPath.isBlank()) {
                client.authPassword(username, ConfigReader.get("sshPassword"));
            } else {
                String passphrase = ConfigReader.get("sshPrivateKeyPassphrase", "");
                KeyProvider keys = passphrase.isBlank()
                        ? client.loadKeys(privateKeyPath)
                        : client.loadKeys(privateKeyPath, passphrase.toCharArray());
                client.authPublickey(username, keys);
            }
            return new SshClient(client);
        } catch (IOException e) {
            closeQuietly(client);
            throw new FrameworkException("❌ Could not connect/authenticate over SSH", e);
        }
    }

    /** Runs a command over a fresh exec channel and waits for it to finish. */
    public CommandResult run(String command) {
        try (Session session = delegate.startSession()) {
            Session.Command exec = session.exec(command);
            String stdout = readFully(exec.getInputStream()).toString(StandardCharsets.UTF_8);
            String stderr = readFully(exec.getErrorStream()).toString(StandardCharsets.UTF_8);
            exec.join(EXEC_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            int exitStatus = exec.getExitStatus() != null ? exec.getExitStatus() : -1;
            return new CommandResult(stdout, stderr, exitStatus);
        } catch (IOException e) {
            throw new FrameworkException("❌ Could not run command \"" + command + "\" over SSH", e);
        }
    }

    /** The last {@code lines} lines of a remote file, via the real {@code tail} command. */
    public String tailLog(String remotePath, int lines) {
        CommandResult result = run("tail -n " + lines + " " + remotePath);
        if (result.exitStatus() != 0) {
            throw new FrameworkException("❌ \"tail\" on \"" + remotePath + "\" exited " + result.exitStatus()
                    + ": " + result.stderr());
        }
        return result.stdout();
    }

    /** Downloads a remote file to a local path over SCP. */
    public void downloadFile(String remotePath, String localPath) {
        try {
            delegate.newSCPFileTransfer().download(remotePath, localPath);
        } catch (IOException e) {
            throw new FrameworkException("❌ Could not download \"" + remotePath + "\" over SCP", e);
        }
    }

    @Override
    public void close() {
        closeQuietly(delegate);
    }

    private static void closeQuietly(net.schmizz.sshj.SSHClient client) {
        try {
            client.close();
        } catch (IOException ignored) {
            // Best-effort cleanup — nothing meaningful to do if the socket is already gone.
        }
    }

    public record CommandResult(String stdout, String stderr, int exitStatus) {
    }
}
