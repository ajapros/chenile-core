package org.chenile.core.schema;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.lang.reflect.Type;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChenileJsonSchemaGeneratorTest {
    public static class Line {
        public String sku;
        public int quantity;
    }

    public static class Order {
        @JsonProperty(value = "order_id", required = true)
        public String orderId;
        public List<Line> lines;
    }

    private final ChenileJsonSchemaGenerator generator = new ChenileJsonSchemaGenerator();

    @Test
    void describesAnObjectTheWayJacksonSeesIt() {
        ObjectNode schema = generator.generate(Order.class);
        assertEquals("object", schema.path("type").asString());
        assertTrue(schema.path("properties").has("order_id"));
        assertTrue(schema.path("properties").has("lines"));
        assertEquals("order_id", schema.path("required").get(0).asString());
        assertEquals("array", schema.path("properties").path("lines").path("type").asString());
        assertFalse(schema.has("$schema"));
    }

    public static class Shipment {
        public Line first;
        public Line second;
    }

    @Test
    void aNamedObjectAndTheTypesItSharesBecomeComponents() {
        ObjectNode components = new ObjectMapper().createObjectNode();
        ObjectNode reference = generator.generateReference(Shipment.class, components);
        assertEquals("#/components/schemas/Shipment", reference.path("$ref").asString());
        assertTrue(components.has("Shipment"));
        assertTrue(components.has("Line"), "Line is used twice, so it is shared: " + components);
        assertEquals("#/components/schemas/Line",
                components.path("Shipment").path("properties").path("first").path("$ref").asString());
    }

    @Test
    void keepsTheElementTypeOfAGenericType() throws NoSuchFieldException {
        Type listOfLines = Order.class.getField("lines").getGenericType();
        ObjectNode schema = generator.generate(listOfLines);
        assertEquals("array", schema.path("type").asString());
        assertTrue(schema.path("items").path("properties").has("sku"));
        assertEquals("integer", schema.path("items").path("properties").path("quantity").path("type").asString());
    }
}
