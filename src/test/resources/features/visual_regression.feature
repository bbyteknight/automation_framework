@web @visual
Feature: Visual regression

  Scenario: The login page matches its visual baseline
    Given the user is on the login page
    Then the page should match its visual baseline "login-page"

  # dynamic_content's own text/images are randomised on every load (the real "dates, ads"
  # problem this checklist item covers), which also varies #content's height — so #page-footer
  # (which that reflows) is ignored too, alongside #content itself. Only the static chrome
  # above #content (the "Fork me on GitHub" banner) is actually compared.
  Scenario: A page with dynamic content matches its visual baseline outside the dynamic area
    When the user visits "https://the-internet.herokuapp.com/dynamic_content"
    Then the page should match its visual baseline "dynamic-content-page" ignoring:
      | #content     |
      | #page-footer |
