package api.clients;

import api.specs.RequestSpecFactory;
import config.ConfigReader;
import io.restassured.RestAssured;
import io.restassured.response.Response;

import java.util.Map;

/**
 * Generic GraphQL query/mutation helper built on REST Assured — POSTs
 * {@code {"query": ..., "variables": ...}} to {@code graphqlApiBaseUrl} and returns the raw
 * {@link Response}, so callers extract whichever fields their own query asked for. See
 * CONTRIBUTING.md "GraphQL and gRPC support".
 */
public class GraphQlClient {

    public Response execute(String query, Map<String, Object> variables) {
        return RestAssured.given()
                .spec(RequestSpecFactory.baseSpec(ConfigReader.get("graphqlApiBaseUrl")))
                .body(Map.of("query", query, "variables", variables))
                .post();
    }

    public Response query(String query) {
        return execute(query, Map.of());
    }
}
