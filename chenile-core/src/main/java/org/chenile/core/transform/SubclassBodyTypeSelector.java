package org.chenile.core.transform;

import org.chenile.base.exception.BadRequestException;
import org.chenile.core.context.ChenileExchange;
import org.chenile.core.errorcodes.ErrorCodes;
import org.chenile.core.model.ChenileServiceDefinition;
import org.chenile.core.model.HttpBindingType;
import org.chenile.core.model.OperationDefinition;
import org.chenile.core.model.ParamDefinition;
import org.chenile.core.polymorph.ChenilePolymorphProvider;
import org.chenile.core.polymorph.ChenilePolymorphVariant;
import org.chenile.core.polymorph.ChenilePolymorphVariant.BodyDiscriminator;
import org.chenile.owiz.Command;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.core.type.TypeReference;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * SubclassBodyTypeSelector uses the Subclass registry to determine the appropriate subclass based on the type to distinguish
 * between subclasses. The type is expected to be at the top level in the JSON.
 * <p>It is also a {@link ChenilePolymorphProvider}: it publishes one variant per subclass registered in
 * {@link SubclassRegistry} for the operation's input type, selected by the body field <code>type</code>.
 * Registrations must be complete before the variants are computed at startup.</p>
 */
public class SubclassBodyTypeSelector implements Command<ChenileExchange>, ChenilePolymorphProvider {
    @Autowired
    SubclassRegistry subclassRegistry;
    @Override
    public void execute(ChenileExchange exchange) throws Exception {
        OperationDefinition od = exchange.getOperationDefinition();
        Class<?> bodyType = od.getInput();
        if (exchange.getBodyType() != null){
            TypeReference<?> ref = exchange.getBodyType();
            bodyType = (Class<?>)ref.getType();
        }
        if (!(exchange.getBody() instanceof String body)) return;

        try {
            Class<?> c = subclassRegistry.determineSubClass(body, bodyType);
            if (c != null) exchange.setBodyType(TransformationClassSelector.convertClassToTypeReference(c));
        }catch(Exception e){
            throw new BadRequestException(ErrorCodes.PAYLOAD_CANNOT_BE_PARSED.getSubError(),
                    new Object[] { body, e.getMessage()}, e);
            }

    }

    @Override
    public List<ChenilePolymorphVariant> getVariants(ChenileServiceDefinition serviceDefinition,
                                                     OperationDefinition operationDefinition) {
        String bodyParamName = operationDefinition.getParams().stream()
                .filter(param -> param.getType() == HttpBindingType.BODY)
                .map(ParamDefinition::getName)
                .findFirst().orElse(null);
        if (bodyParamName == null || operationDefinition.getInput() == null) return List.of();
        List<ChenilePolymorphVariant> variants = new ArrayList<>();
        for (Map.Entry<String, Class<?>> entry : subclassRegistry.getSubclasses(operationDefinition.getInput()).entrySet()) {
            variants.add(new ChenilePolymorphVariant(
                    variantName(operationDefinition, entry.getKey()),
                    null,
                    Map.<String, Type>of(bodyParamName, entry.getValue()),
                    Map.of(),
                    Map.of(),
                    Map.of(),
                    new BodyDiscriminator("type", entry.getKey()),
                    List.of()));
        }
        return variants;
    }
}
