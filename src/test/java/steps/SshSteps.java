package steps;

import context.ScenarioContext;
import exceptions.FrameworkException;
import hooks.SshTestInfraHooks;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.testng.Assert;
import ssh.SshClient;
import ssh.SshClient.CommandResult;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public class SshSteps {

    private final ScenarioContext scenarioContext;

    public SshSteps(ScenarioContext scenarioContext) {
        this.scenarioContext = scenarioContext;
    }

    // Stands in for a real application/deployment writing a log file on the server — this
    // framework has no application of its own to drive, the same reasoning as
    // steps.NoSqlSteps'/steps.EmailSteps' own simulated-action steps.
    @Given("the server log {string} contains:")
    public void theServerLogContains(String fileName, String content) {
        try {
            Files.writeString(SshTestInfraHooks.serverRootDir().resolve(fileName), content, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new FrameworkException("❌ Could not write fixture log \"" + fileName + "\"", e);
        }
    }

    @Given("I connect to the server over SSH")
    public void iConnectToTheServerOverSsh() {
        scenarioContext.set(SshClient.CONTEXT_KEY, SshClient.connect());
    }

    @When("I run the command {string} on the server")
    public void iRunTheCommandOnTheServer(String command) {
        scenarioContext.set("sshCommandResult", sshClient().run(command));
    }

    @When("I tail the last {int} line\\(s) of log {string}")
    public void iTailTheLastLinesOfLog(int lines, String fileName) {
        scenarioContext.set("sshLogTail", sshClient().tailLog(fileName, lines));
    }

    @When("I download the server log {string} to {string}")
    public void iDownloadTheServerLogTo(String remoteFileName, String localPath) {
        sshClient().downloadFile(remoteFileName, localPath);
    }

    @Then("the command output should contain {string}")
    public void theCommandOutputShouldContain(String expected) {
        CommandResult result = scenarioContext.get("sshCommandResult", CommandResult.class);
        Assert.assertTrue(result.stdout().contains(expected),
                "Expected command output to contain \"" + expected + "\" but was: " + result.stdout());
    }

    @Then("the server log should contain {string}")
    public void theServerLogShouldContain(String expected) {
        String tail = scenarioContext.get("sshLogTail", String.class);
        Assert.assertTrue(tail.contains(expected),
                "Expected the tailed log to contain \"" + expected + "\" but was: " + tail);
    }

    @Then("the downloaded file {string} should contain {string}")
    public void theDownloadedFileShouldContain(String localPath, String expected) throws IOException {
        String content = Files.readString(Path.of(localPath));
        Assert.assertTrue(content.contains(expected),
                "Expected the downloaded file to contain \"" + expected + "\" but was: " + content);
    }

    private SshClient sshClient() {
        return scenarioContext.get(SshClient.CONTEXT_KEY, SshClient.class);
    }
}
