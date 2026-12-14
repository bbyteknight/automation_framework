@api @wiremock @smoke
Feature: Service virtualization with WireMock

  Stubs api.restful-api.dev — the third-party API api.clients.ObjectClient already calls — so
  these tests don't depend on its real-time availability. hooks.WireMockTestInfraHooks starts
  an embedded WireMock server (docker-compose-wiremock.yml runs the exact same stub mappings as
  a genuinely standalone Docker container instead) and, when thirdPartyApiMode=mock (the
  default for @wiremock scenarios), redirects restfulApiBaseUrl at it — no code change needed
  in ObjectClient. Set thirdPartyApiMode=real to run the exact same scenarios against the live
  API instead; see CONTRIBUTING.md "Service virtualization (WireMock)".

  Scenario: A stub registered dynamically for this scenario is returned
    Given the third-party API stubs a GET to "/objects/wiremock-demo" returning status 200 and body:
      """
      {
        "id": "wiremock-demo",
        "name": "Stubbed Object",
        "data": { "source": "wiremock-stub" }
      }
      """
    When the object with id "wiremock-demo" is requested
    Then the stubbed object's "name" field should be "Stubbed Object"

  Scenario: A stub mapping committed to the repo is served automatically
    When the object with id "committed-demo" is requested
    Then the stubbed object's "name" field should be "Committed Demo Object"
