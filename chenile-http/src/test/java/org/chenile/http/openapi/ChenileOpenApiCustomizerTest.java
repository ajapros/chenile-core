package org.chenile.http.openapi;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import org.chenile.base.exception.ConfigurationException;
import org.chenile.core.init.ChenilePolymorphInitializer;
import org.chenile.core.model.ChenileConfiguration;
import org.chenile.core.model.ChenileServiceDefinition;
import org.chenile.core.model.HTTPMethod;
import org.chenile.core.model.OperationDefinition;
import org.chenile.core.polymorph.ChenilePolymorphVariant;
import org.chenile.core.schema.ChenileJsonSchemaGenerator;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** A path expanded for a variant must not collide with an operation that already exists. */
class ChenileOpenApiCustomizerTest {

    @Test
    void anExpandedPathThatCollidesWithAnExistingOperationFailsStartup() {
        ChenileConfiguration configuration = configurationWithVariant("history");
        OpenAPI openApi = new OpenAPI().paths(new Paths()
                .addPathItem("/orders/{id}/history", new PathItem().get(new Operation().operationId("history"))));
        assertThrows(ConfigurationException.class, () -> customizer(configuration).customise(openApi));
    }

    @Test
    void describingTheSameDocumentTwiceIsNotACollision() {
        ChenileConfiguration configuration = configurationWithVariant("history");
        OpenAPI openApi = new OpenAPI();
        ChenileOpenApiCustomizer customizer = customizer(configuration);
        customizer.customise(openApi);
        assertDoesNotThrow(() -> customizer.customise(openApi));
    }

    private ChenileOpenApiCustomizer customizer(ChenileConfiguration configuration) {
        return new ChenileOpenApiCustomizer(configuration, new ChenileJsonSchemaGenerator(),
                new ChenilePolymorphInitializer(configuration, null));
    }

    private ChenileConfiguration configurationWithVariant(String event) {
        OperationDefinition od = new OperationDefinition();
        od.setName("process");
        od.setUrl("/orders/{id}/{event}");
        od.setHttpMethod(HTTPMethod.GET);
        od.setVariants(List.of(new ChenilePolymorphVariant("orders_process_" + event, "an event", Map.of(),
                Map.of(), Map.of(), Map.of("event", event))));
        ChenileServiceDefinition sd = new ChenileServiceDefinition();
        sd.setId("orders");
        sd.setOperations(new ArrayList<>(List.of(od)));
        ChenileConfiguration configuration = new ChenileConfiguration("test", null);
        configuration.setService("orders", sd);
        return configuration;
    }
}
