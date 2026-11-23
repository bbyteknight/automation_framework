@web @a11y
Feature: Accessibility

  Scenario: The login page has no critical accessibility violations
    Given the user is on the login page
    Then the page should have no critical accessibility violations

  Scenario: The secure area has no critical accessibility violations
    Given the user is on the login page
    When the user logs in with the "standardUser" test account
    Then the user should land on the secure area
    And the page should have no critical accessibility violations
