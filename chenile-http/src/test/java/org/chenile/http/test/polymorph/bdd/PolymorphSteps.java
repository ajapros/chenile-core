package org.chenile.http.test.polymorph.bdd;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.spring.CucumberContextConfiguration;
import org.chenile.core.model.ChenileConfiguration;
import org.chenile.core.model.OperationDefinition;
import org.chenile.core.polymorph.ChenilePolymorphVariant;
import org.chenile.http.test.TestChenileHttp;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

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
