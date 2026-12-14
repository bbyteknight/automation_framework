@api @graphql @smoke
Feature: GraphQL API support

  Queries the public GraphQL Countries API (https://countries.trevorblades.com/) via
  api.clients.GraphQlClient, a generic query/mutation helper built on REST Assured — see
  CONTRIBUTING.md "GraphQL and gRPC support".

  Scenario: Querying a country by code returns its name and capital
    When a GraphQL query for country "US" requesting "name" and "capital" is executed
    Then the GraphQL response's "name" field for the country should be "United States"
    And the GraphQL response's "capital" field for the country should be "Washington D.C."
