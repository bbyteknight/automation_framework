package hooks;

import config.ConfigReader;
import exceptions.FrameworkException;
import io.cucumber.java.AfterAll;
import io.cucumber.java.Before;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.sshd.common.file.virtualfs.VirtualFileSystemFactory;
import org.apache.sshd.scp.server.ScpCommandFactory;
import org.apache.sshd.server.SshServer;
import org.apache.sshd.server.keyprovider.SimpleGeneratorHostKeyProvider;
import org.apache.sshd.sftp.server.SftpSubsystemFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;

/**
 * Self-contained SSH test infrastructure for {@code @ssh} scenarios: starts an in-process, pure
 * Java embedded SSH server (Apache MINA SSHD) — no native sshd, no docker — and points {@code
 * ssh.SshClient} at it via system properties, the same "zero setup on dev" idea as {@code
 * hooks.MessageQueueTestInfraHooks}'/{@code hooks.EmailTestInfraHooks}' embedded fakes. A real
 * environment would point {@code sshHost}/{@code sshPort}/{@code sshUsername} and a real
 * credential (private key via {@code sshPrivateKeyPath}, or the {@code sshPassword} secret) via
 * config instead — see CONTRIBUTING.md "SSH and server utilities".
 *
 * <p>Exec commands ({@code cat}/{@code tail}) are served by {@link ServerLogCommand} rather than
 * an OS shell, so the same scenarios behave identically on Windows and Linux; SCP downloads and
 * SFTP are the genuine protocol implementations (Apache MINA SSHD's {@code scp}/{@code sftp}
 * modules), rooted at a temp directory via {@link VirtualFileSystemFactory}.
 */
public class SshTestInfraHooks {

    private static final Logger logger = LogManager.getLogger(SshTestInfraHooks.class);

    /** Fixed test-only credential for the embedded server — not a real secret, it only
     * authenticates against this in-memory fake server for the lifetime of this JVM. */
    public static final String TEST_USERNAME = "tester";
    public static final String TEST_PASSWORD = "Test@12345";

    private static volatile SshServer sshServer;
    private static volatile Path serverRootDir;

    @Before("@ssh")
    public synchronized void startEmbeddedServerIfNeeded() {
        if (sshServer != null) {
            return;
        }
        try {
            serverRootDir = Files.createTempDirectory("ssh-test-infra");
            int port = Integer.parseInt(ConfigReader.get("sshPort", "0"));

            sshServer = SshServer.setUpDefaultServer();
            sshServer.setHost("localhost");
            sshServer.setPort(port);
            sshServer.setKeyPairProvider(new SimpleGeneratorHostKeyProvider(serverRootDir.resolve("hostkey.ser")));
            sshServer.setPasswordAuthenticator((username, password, session) ->
                    TEST_USERNAME.equals(username) && TEST_PASSWORD.equals(password));
            sshServer.setFileSystemFactory(new VirtualFileSystemFactory(serverRootDir));
            sshServer.setSubsystemFactories(Collections.singletonList(new SftpSubsystemFactory()));
            sshServer.setCommandFactory(new ScpCommandFactory.Builder()
                    .withDelegate(ServerLogCommand.factory(serverRootDir))
                    .build());
            sshServer.start();

            System.setProperty("sshHost", "localhost");
            System.setProperty("sshPort", String.valueOf(sshServer.getPort()));
            System.setProperty("sshUsername", TEST_USERNAME);
            System.setProperty("sshPassword", TEST_PASSWORD);

            logger.info("🔑 Embedded fake SSH server (Apache MINA SSHD) started [localhost:{}], root={}.",
                    sshServer.getPort(), serverRootDir);
        } catch (IOException e) {
            throw new FrameworkException("❌ Could not start the embedded SSH server", e);
        }
    }

    /** The embedded server's file system root — steps.SshSteps writes scenario fixture files
     * (e.g. a fake log) directly here, the same "stand in for a real app" idea as
     * {@code hooks.EmailTestInfraHooks#registerMailbox}. */
    public static Path serverRootDir() {
        return serverRootDir;
    }

    @AfterAll
    public static void stopEmbeddedServer() {
        if (sshServer == null) {
            return;
        }
        try {
            sshServer.stop();
            logger.info("🔌 Embedded fake SSH server stopped.");
        } catch (IOException e) {
            logger.warn("⚠️ Failed to stop the embedded SSH server: {}", e.getMessage());
        } finally {
            sshServer = null;
            serverRootDir = null;
        }
    }
}
