package org.chenile.http.test.polymorph;

import org.chenile.core.context.ChenileExchange;
import org.chenile.core.model.ChenileServiceDefinition;
import org.chenile.core.model.OperationDefinition;
import org.chenile.core.polymorph.ChenilePolymorphProvider;
import org.chenile.core.polymorph.ChenilePolymorphVariant;
import org.chenile.core.transform.TransformationClassSelector;
import org.chenile.owiz.Command;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Types a ticket event's payload from the eventId path variable, and lists the same events as variants. It
 * declines (sets no type) for events it does not know, so the selector fallback applies.
 */
public class TicketEventBodyTypeSelector implements Command<ChenileExchange>, ChenilePolymorphProvider {
    private final Map<String, Class<?>> payloadTypes = new LinkedHashMap<>();

    public TicketEventBodyTypeSelector() {
        payloadTypes.put("open", OpenTicketPayload.class);
        payloadTypes.put("close", CloseTicketPayload.class);
    }

    @Override
    public void execute(ChenileExchange exchange) {
        Class<?> payloadType = payloadTypes.get(exchange.getHeader("eventId", String.class));
        if (payloadType == null) return;
        exchange.setBodyType(TransformationClassSelector.convertClassToTypeReference(payloadType));
    }

    @Override
    public List<ChenilePolymorphVariant> getVariants(ChenileServiceDefinition serviceDefinition,
                                                     OperationDefinition operationDefinition) {
        List<ChenilePolymorphVariant> variants = new ArrayList<>();
        for (Map.Entry<String, Class<?>> entry : payloadTypes.entrySet()) {
            variants.add(new ChenilePolymorphVariant(
                    variantName(operationDefinition, entry.getKey()),
                    entry.getKey() + " a ticket",
                    Map.<String, Type>of("payload", entry.getValue()),
                    Map.of(),
                    Map.of(),
                    Map.of("eventId", entry.getKey()),
                    null,
                    List.of("ticket." + entry.getKey())));
        }
        return variants;
    }
}
