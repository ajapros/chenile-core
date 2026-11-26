package org.chenile.mcp.test;

import org.chenile.core.context.ChenileExchange;
import org.chenile.core.transform.TransformationClassSelector;
import org.chenile.owiz.Command;

/**
 * Types the foo payload inside the chenile-highway: event e1 carries an {@link E1Payload}. Other events keep the
 * operation's input type.
 */
public class FooBodyTypeSelector implements Command<ChenileExchange> {
    @Override
    public void execute(ChenileExchange exchange) {
        if ("e1".equals(exchange.getHeader("eventId"))) {
            exchange.setBodyType(TransformationClassSelector.convertClassToTypeReference(E1Payload.class));
        }
    }
}
