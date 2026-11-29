package org.chenile.http.test.polymorph.bdd;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.cucumber.spring.CucumberContextConfiguration;
import org.chenile.core.model.ChenileConfiguration;
import org.chenile.core.model.OperationDefinition;
import org.chenile.core.polymorph.ChenilePolymorphVariant;
import org.chenile.http.test.TestChenileHttp;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Steps that read the published contract (contract names, descriptions, variants) that chenile-core resolved at
 * startup. Requests use the shared REST steps of cucumber-utils.
 */
@CucumberContextConfiguration
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, classes = TestChenileHttp.class)
@AutoConfigureMockMvc
@ActiveProfiles("unittest")
public class PolymorphSteps {
    @Autowired ChenileConfiguration chenileConfiguration;
    @Autowired MockMvc mvc;
    private JsonNode openApi;

    @Given("dummy")
    public void dummy() {
    }

    @Then("operation {string} of service {string} has contract name {string}")
    public void contractName(String operation, String service, String contractName) {
        assertEquals(contractName, operation(service, operation).getContractName());
    }

    @Then("operation {string} of service {string} has description {string}")
    public void description(String operation, String service, String description) {
        assertEquals(description, operation(service, operation).getDescription());
    }

    @Then("operation {string} of service {string} has variants {string}")
    public void variants(String operation, String service, String names) {
        List<String> expected = names.isEmpty() ? List.of() : Arrays.stream(names.split(",")).sorted().toList();
        List<String> actual = operation(service, operation).getVariants().stream()
                .map(ChenilePolymorphVariant::name).sorted().toList();
        assertEquals(expected, actual);
    }

    @Then("variant {string} of operation {string} of service {string} has description {string}")
    public void variantDescription(String variant, String operation, String service, String description) {
        assertEquals(description, variant(service, operation, variant).description());
    }

    @Then("variant {string} of operation {string} of service {string} needs authorities {string}")
    public void variantAuthorities(String variant, String operation, String service, String authorities) {
        assertEquals(Arrays.asList(authorities.split(",")), variant(service, operation, variant).authorities());
    }

    @Then("variant {string} of operation {string} of service {string} is selected by body field {string} = {string}")
    public void variantDiscriminator(String variant, String operation, String service, String field, String value) {
        ChenilePolymorphVariant.BodyDiscriminator discriminator =
                variant(service, operation, variant).bodyDiscriminator();
        assertNotNull(discriminator);
        assertEquals(field, discriminator.field());
        assertEquals(value, discriminator.value());
    }

    @When("I read the OpenAPI document")
    public void readOpenApi() throws Exception {
        String json = mvc.perform(get("/v3/api-docs")).andReturn().getResponse().getContentAsString();
        openApi = new ObjectMapper().readTree(json);
    }

    @Then("the OpenAPI operation {string} {string} has id {string}")
    public void openApiOperationId(String method, String path, String operationId) {
        assertEquals(operationId, openApiOperation(method, path).path("operationId").asString());
    }

    @Then("the OpenAPI operation {string} {string} has summary {string}")
    public void openApiSummary(String method, String path, String summary) {
        assertEquals(summary, openApiOperation(method, path).path("summary").asString());
    }

    @Then("the OpenAPI operation {string} {string} needs authorities {string}")
    public void openApiAuthorities(String method, String path, String authorities) {
        JsonNode published = openApiOperation(method, path).path("x-chenile-authorities");
        assertTrue(published.isArray(), "x-chenile-authorities is not a list: " + published);
        List<String> actual = new ArrayList<>();
        published.forEach(node -> actual.add(node.asString()));
        assertEquals(Arrays.asList(authorities.split(",")), actual);
    }

    @Then("the OpenAPI operation {string} {string} takes one of {int} bodies discriminated by {string}")
    public void openApiOneOf(String method, String path, int count, String field) {
        JsonNode schema = openApiOperation(method, path)
                .path("requestBody").path("content").path("application/json").path("schema");
        assertEquals(count, schema.path("oneOf").size(), "oneOf: " + schema);
        assertEquals(field, schema.path("discriminator").path("propertyName").asString());
    }

    private JsonNode openApiOperation(String method, String path) {
        assertNotNull(openApi, "Read the OpenAPI document first");
        JsonNode operation = openApi.path("paths").path(path).path(method.toLowerCase());
        assertTrue(operation.isObject(), "No OpenAPI operation " + method + " " + path);
        return operation;
    }

    private OperationDefinition operation(String service, String operation) {
        return chenileConfiguration.getServices().get(service).getOperations().stream()
                .filter(od -> od.getName().equals(operation))
                .findFirst().orElseThrow(() -> new AssertionError("No operation " + service + "." + operation));
    }

    private ChenilePolymorphVariant variant(String service, String operation, String variant) {
        return operation(service, operation).getVariants().stream()
                .filter(v -> v.name().equals(variant))
                .findFirst().orElseThrow(() -> new AssertionError("No variant " + variant));
    }
}
