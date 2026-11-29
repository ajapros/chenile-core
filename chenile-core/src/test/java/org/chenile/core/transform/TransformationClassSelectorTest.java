package org.chenile.core.transform;

import org.chenile.base.exception.ServerException;
import org.chenile.core.context.ChenileExchange;
import org.chenile.core.model.ChenileServiceDefinition;
import org.chenile.core.model.HttpBindingType;
import org.chenile.core.model.OperationDefinition;
import org.chenile.core.model.ParamDefinition;
import org.chenile.core.polymorph.ChenilePolymorphVariant;
import org.chenile.core.polymorph.ChenilePolymorphVariant.BodyDiscriminator;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The selector fallback switch and variant matching in the typing step. */
class TransformationClassSelectorTest {
    public static class Payload {
    }

    @Test
    void aDecliningSelectorFallsBackToTheDefaultTypeByDefault() {
        ChenileExchange exchange = exchange(operationWithDecliningSelector());
        new TransformationClassSelector(true).doPreProcessing(exchange);
        assertEquals(Payload.class, exchange.getBodyType().getType());
    }

    @Test
    void theFallbackCanBeSwitchedOff() {
        ChenileExchange exchange = exchange(operationWithDecliningSelector());
        new TransformationClassSelector(false).doPreProcessing(exchange);
        assertNull(exchange.getBodyType());
    }

    @Test
    void theVariantMatchingMoreSelectingValuesWins() {
        OperationDefinition od = operationWithDecliningSelector();
        od.setVariants(List.of(
                variant("any", Map.of(), null),
                variant("open", Map.of("eventId", "open"), null),
                variant("openCar", Map.of("eventId", "open"), new BodyDiscriminator("type", "car"))));
        ChenileExchange exchange = exchange(od);
        exchange.setHeader("eventId", "open");
        exchange.setBody("{\"nested\": {\"type\": \"truck\"}, \"type\": \"car\", \"rest\": [1, 2]}");
        new TransformationClassSelector().doPreProcessing(exchange);
        assertEquals("openCar", exchange.getPolymorphVariant().name());
    }

    @Test
    void anUnconstrainedVariantMatchesWhenNoOtherDoes() {
        OperationDefinition od = operationWithDecliningSelector();
        od.setVariants(List.of(variant("any", Map.of(), null), variant("open", Map.of("eventId", "open"), null)));
        ChenileExchange exchange = exchange(od);
        exchange.setHeader("eventId", "close");
        new TransformationClassSelector().doPreProcessing(exchange);
        assertEquals("any", exchange.getPolymorphVariant().name());
    }

    @Test
    void aTieBetweenVariantsIsAnError() {
        OperationDefinition od = operationWithDecliningSelector();
        od.setVariants(List.of(
                variant("byEvent", Map.of("eventId", "open"), null),
                variant("byType", Map.of(), new BodyDiscriminator("type", "car"))));
        ChenileExchange exchange = exchange(od);
        exchange.setHeader("eventId", "open");
        exchange.setBody(Map.of("type", "car"));
        assertThrows(ServerException.class, () -> new TransformationClassSelector().doPreProcessing(exchange));
    }

    private OperationDefinition operationWithDecliningSelector() {
        OperationDefinition od = new OperationDefinition();
        od.setName("op");
        od.setInput(Payload.class);
        ParamDefinition body = new ParamDefinition();
        body.setName("payload");
        body.setType(HttpBindingType.BODY);
        body.setParamType(Payload.class);
        od.setParams(List.of(body));
        od.setBodyTypeSelector(exchange -> { });
        return od;
    }

    private ChenileExchange exchange(OperationDefinition od) {
        ChenileServiceDefinition sd = new ChenileServiceDefinition();
        sd.setId("svc");
        ChenileExchange exchange = new ChenileExchange();
        exchange.setServiceDefinition(sd);
        exchange.setOperationDefinition(od);
        exchange.setHeaders(new HashMap<>());
        return exchange;
    }

    private ChenilePolymorphVariant variant(String name, Map<String, Object> fixed, BodyDiscriminator discriminator) {
        return new ChenilePolymorphVariant(name, null, Map.of(), Map.of(), Map.of(), fixed, discriminator, List.of());
    }
}
