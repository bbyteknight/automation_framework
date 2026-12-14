@api @pact @smoke
Feature: Consumer-driven contract testing (Pact)

  Defines the request/response shape api.clients.ObjectClient expects from the Objects API as
  a Pact contract, then asserts the real client call satisfies it against Pact's own mock
  server — generating target/pacts/AutomationFramework-ObjectsApi.json on success. See
  CONTRIBUTING.md "Contract testing (Pact)" for how that contract is then verified against a
  provider (get-pact-demo-object.json, a WireMock mapping matching this exact interaction) and
  published to a Pact Broker.

  Scenario: The object client's contract with the Objects API is honoured
    Given a consumer contract expects "AutomationFramework" calling "ObjectsApi" for a GET to "/objects/pact-demo" to return status 200 and body:
      """
      {"id": "pact-demo", "name": "Pact Demo Object", "data": {"source": "pact-contract"}}
      """
    Then the real object client call matches that contract
