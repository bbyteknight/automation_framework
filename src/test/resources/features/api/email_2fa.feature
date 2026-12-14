@api @email @smoke
Feature: Email, OTP and 2FA automation

  Validates against an in-process, pure-Java fake SMTP/IMAP server (GreenMail, started by
  hooks.EmailTestInfraHooks for any @email scenario) and a real TOTP (RFC 6238) code
  generator/verifier (utils.TotpGenerator) — zero external setup. Point mailImapHost/
  mailImapPort at a real mailbox via config to run the email steps against it instead; see
  CONTRIBUTING.md "Email, OTP and 2FA automation".

  Scenario: A new user's registration email is received and its link/code are extracted
    When a new user registers with email "new.user@example.test"
    Then a confirmation email should arrive for "new.user@example.test" with subject "Confirm your account"
    And the confirmation email's verification link should start with "https://"
    And the confirmation email's verification code should be a 6-digit number

  Scenario: A generated TOTP code is valid for a 2FA login
    Given a 2FA secret has been provisioned for "new.user@example.test"
    When the current TOTP code is generated for that 2FA secret
    Then the generated TOTP code should be valid
