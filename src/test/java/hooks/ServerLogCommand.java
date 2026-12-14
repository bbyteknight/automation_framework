package hooks;

import org.apache.sshd.server.channel.ChannelSession;
import org.apache.sshd.server.command.AbstractCommandSupport;
import org.apache.sshd.server.command.CommandFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Minimal, in-JVM "exec" command handler for {@link SshTestInfraHooks}' embedded SSH server:
 * understands exactly {@code cat <file>} and {@code tail -n <N> <file>}, reading directly from
 * the server's root directory in pure Java rather than delegating to an OS shell — so the same
 * embedded server (and the same {@code @ssh} scenarios) behaves identically on Windows and Linux
 * CI. A real server needs no such shim; {@code ssh.SshClient#tailLog} sends the exact same
 * {@code tail -n <N> <file>} a real Linux host would run.
 */
final class ServerLogCommand extends AbstractCommandSupport {

    private final Path rootDir;

    private ServerLogCommand(String command, Path rootDir) {
        super(command, null);
        this.rootDir = rootDir;
    }

    static CommandFactory factory(Path rootDir) {
        return (channel, command) -> new ServerLogCommand(command, rootDir);
    }

    @Override
    public void run() {
        int exitCode = 0;
        try {
            String output = execute(getCommand());
            getOutputStream().write(output.getBytes(StandardCharsets.UTF_8));
            getOutputStream().flush();
        } catch (IOException e) {
            exitCode = 1;
            writeQuietly(e.getMessage());
        }
        onExit(exitCode);
    }

    @Override
    public void destroy(ChannelSession channel) {
        // No background resources held between run() calls — nothing to release.
    }

    private String execute(String command) throws IOException {
        String[] parts = command.trim().split("\\s+");
        if (parts.length == 0) {
            throw new IOException("Empty command");
        }
        return switch (parts[0]) {
            case "cat" -> Files.readString(rootDir.resolve(parts[parts.length - 1]));
            case "tail" -> tail(parts);
            default -> throw new IOException("Unsupported command on the embedded test SSH server: " + command);
        };
    }

    private String tail(String[] parts) throws IOException {
        int lines = 10;
        for (int i = 0; i < parts.length - 1; i++) {
            if ("-n".equals(parts[i])) {
                lines = Integer.parseInt(parts[i + 1]);
            }
        }
        List<String> allLines = Files.readAllLines(rootDir.resolve(parts[parts.length - 1]));
        int from = Math.max(0, allLines.size() - lines);
        return String.join(System.lineSeparator(), allLines.subList(from, allLines.size()));
    }

    private void writeQuietly(String message) {
        try {
            getErrorStream().write(String.valueOf(message).getBytes(StandardCharsets.UTF_8));
            getErrorStream().flush();
        } catch (IOException ignored) {
            // Best-effort — the exec channel is already failing, nothing more to do.
        }
    }
}
