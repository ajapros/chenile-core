package org.chenile.mcp.test;

import org.chenile.core.context.ChenileExchange;
import org.chenile.core.transform.TransformationClassSelector;
import org.chenile.owiz.Command;

/**
 * Types the foo payload inside the chenile-highway: event e1 carries an {@link E1Payload}. Other events use the
 * operation's input type. A registered selector owns the decision (TransformationClassSelector does not fall back
 * to the default type), so it must set a body type in every case.
 */
public class FooBodyTypeSelector implements Command<ChenileExchange> {
    @Override
    public void execute(ChenileExchange exchange) {
        Class<?> bodyType = "e1".equals(exchange.getHeader("eventId"))
                ? E1Payload.class
                : exchange.getOperationDefinition().getInput();
        exchange.setBodyType(TransformationClassSelector.convertClassToTypeReference(bodyType));
    }
}
