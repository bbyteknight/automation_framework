@api @ssh @smoke
Feature: SSH and server utilities

  Validates against an in-process, embedded SSH server (Apache MINA SSHD — hooks.SshTestInfraHooks,
  started for any @ssh scenario) via real SSH/SCP (ssh.SshClient), zero external setup. Point
  sshHost/sshPort/sshUsername (and a private key via sshPrivateKeyPath, or the sshPassword secret)
  at a real server via config to run this against it instead; see CONTRIBUTING.md "SSH and server
  utilities".

  Scenario: Running a command and tailing a log over a real SSH session
    Given the server log "app.log" contains:
      """
      2026-01-01 10:00:00 INFO  Application started
      2026-01-01 10:00:01 INFO  Listening on port 8080
      2026-01-01 10:00:02 ERROR Failed to connect to payment-service
      """
    And I connect to the server over SSH
    When I run the command "cat app.log" on the server
    Then the command output should contain "Application started"
    When I tail the last 2 line(s) of log "app.log"
    Then the server log should contain "Failed to connect to payment-service"

  Scenario: Downloading a server log over SCP
    Given the server log "download.log" contains:
      """
      2026-01-01 09:00:00 INFO  Nightly batch job completed successfully
      """
    And I connect to the server over SSH
    When I download the server log "download.log" to "target/downloaded-server.log"
    Then the downloaded file "target/downloaded-server.log" should contain "batch job completed successfully"
