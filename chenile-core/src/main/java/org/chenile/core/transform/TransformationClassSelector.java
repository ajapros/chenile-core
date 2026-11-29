package org.chenile.core.transform;

import org.chenile.base.exception.ServerException;
import org.chenile.core.context.ChenileExchange;
import org.chenile.core.errorcodes.ErrorCodes;
import org.chenile.core.interceptors.BaseChenileInterceptor;
import org.chenile.core.model.ChenileServiceDefinition;
import org.chenile.core.model.HttpBindingType;
import org.chenile.core.model.OperationDefinition;
import org.chenile.core.util.convert.ChenileTypeUtils;
import org.chenile.core.polymorph.ChenilePolymorphProvider;
import org.chenile.core.polymorph.ChenilePolymorphVariant;
import org.chenile.core.polymorph.ChenilePolymorphVariant.BodyDiscriminator;
import org.chenile.owiz.Command;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.lang.reflect.Type;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Selects the target Java type for the request body and stores it in
 * {@link ChenileExchange#getBodyType()} for the following {@code Transformer} interceptor.
 *
 * <p>Selection runs in this order:
 * <ol>
 *   <li>An operation-level body type selector, if configured.</li>
 *   <li>Otherwise, a service-level body type selector, if configured.</li>
 *   <li>Otherwise, the static operation and BODY parameter metadata, resolved by
 *       {@link #setDefaultBodyType(ChenileExchange)}.</li>
 * </ol>
 * If a registered selector leaves the body type unset, the static metadata is used as a fallback
 * too, unless {@code chenile.transform.selector-fallback=false}, in which case the body stays as it
 * arrived (for example a raw string). On the default path, the chosen {@link Type} is kept in a
 * {@link TypeReference} so that parameterized request bodies, such as {@code List<MyRequest>},
 * retain their element type through JSON conversion. A configured selector is responsible for
 * setting the exchange body type. The following {@code Transformer} uses this type to convert
 * raw JSON, decoded maps, decoded collections, and JSON nodes before service arguments are
 * bound. Already-compatible decoded values are preserved, and ordinary Java object bodies are
 * passed through unchanged.
 *
 * <p>For a polymorphic operation (one with variants, see {@link ChenilePolymorphProvider}), this step
 * also records the variant of the request in {@link ChenileExchange#getPolymorphVariant()}, before any
 * selector runs. The provider may resolve it itself; otherwise a variant matches when all its fixed
 * parameter values equal the request's bound headers and path variables, and its body discriminator (if
 * any) equals the body's top-level field. The body field is read with a streaming parser that stops at
 * that field, so the body is not parsed twice. The variant with the most matching values wins; a tie is
 * an error, and no match leaves the variant unset.</p>
 *
 * @author Raja Shankar Kolluru
 */

public class TransformationClassSelector extends BaseChenileInterceptor {
    private final boolean selectorFallback;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public TransformationClassSelector() {
        this(true);
    }

    /**
     * @param selectorFallback whether to use the default body type when a registered selector sets none
     *                         ({@code chenile.transform.selector-fallback})
     */
    public TransformationClassSelector(boolean selectorFallback) {
        this.selectorFallback = selectorFallback;
    }

    @Override
    public void doPreProcessing(ChenileExchange exchange) {
        resolveVariant(exchange);
        // Has a body type selector been registered against the service definition or operation definition
        // if so invoke it
        Command<ChenileExchange> bts = obtainBodyTypeSelector(exchange);
        if (bts == null) {
            setDefaultBodyType(exchange);
            return;
        }
        try {
            bts.execute(exchange);
        } catch (Exception e) {
            throw new ServerException(ErrorCodes.BODY_TYPE_SELECTOR_ERROR.getSubError(), new Object[]{});
        }
        if (exchange.getBodyType() == null && selectorFallback) setDefaultBodyType(exchange);
    }

    private void resolveVariant(ChenileExchange exchange) {
        OperationDefinition od = exchange.getOperationDefinition();
        List<ChenilePolymorphVariant> variants = od.getVariants();
        if (variants == null || variants.isEmpty()) return;
        ChenilePolymorphProvider provider = od.getPolymorphProvider();
        ChenilePolymorphVariant variant = provider == null ? null : provider.resolveVariant(exchange, od);
        exchange.setPolymorphVariant(variant != null ? variant : matchVariant(exchange, variants));
    }

    private ChenilePolymorphVariant matchVariant(ChenileExchange exchange, List<ChenilePolymorphVariant> variants) {
        Map<String, String> bodyFields = new HashMap<>();
        ChenilePolymorphVariant best = null;
        int bestScore = -1;
        boolean tie = false;
        for (ChenilePolymorphVariant variant : variants) {
            int score = score(exchange, variant, bodyFields);
            if (score < 0 || score < bestScore) continue;
            tie = score == bestScore;
            if (score > bestScore) {
                best = variant;
                bestScore = score;
            }
        }
        if (tie) {
            throw new ServerException(ErrorCodes.AMBIGUOUS_POLYMORPH_REQUEST.getSubError(),
                    new Object[]{exchange.getServiceDefinition().getId(), exchange.getOperationDefinition().getName(),
                            best.name()});
        }
        return best;
    }

    /** The number of the variant's selecting values that the request matches, or -1 if any does not match. */
    private int score(ChenileExchange exchange, ChenilePolymorphVariant variant, Map<String, String> bodyFields) {
        int score = 0;
        for (Map.Entry<String, Object> fixed : variant.fixedParameterValues().entrySet()) {
            Object actual = exchange.getHeader(fixed.getKey());
            if (actual == null || !String.valueOf(fixed.getValue()).equals(String.valueOf(actual))) return -1;
            score++;
        }
        BodyDiscriminator discriminator = variant.bodyDiscriminator();
        if (discriminator == null) return score;
        String actual = bodyFields.computeIfAbsent(discriminator.field(),
                field -> readTopLevelField(exchange.getBody(), field));
        return discriminator.value().equals(actual) ? score + 1 : -1;
    }

    /**
     * Reads one top-level field of the body without binding the whole body: a map is looked up, and JSON text
     * is streamed only until the field is found. Returns null if the field is absent, not a scalar, or the body
     * cannot be read (the transformers report unreadable bodies).
     */
    private String readTopLevelField(Object body, String field) {
        if (body instanceof Map<?, ?> map) {
            Object value = map.get(field);
            return value == null ? null : String.valueOf(value);
        }
        String json = body instanceof String text ? text : body instanceof JsonNode node ? node.toString() : null;
        if (json == null) return null;
        try (JsonParser parser = objectMapper.createParser(json)) {
            if (parser.nextToken() != JsonToken.START_OBJECT) return null;
            while (parser.nextToken() == JsonToken.PROPERTY_NAME) {
                String name = parser.currentName();
                JsonToken value = parser.nextToken();
                if (value == null) return null;
                if (field.equals(name)) return value.isScalarValue() ? parser.getValueAsString() : null;
                parser.skipChildren();
            }
            return null;
        } catch (JacksonException e) {
            return null;
        }
    }

    private Command<ChenileExchange> obtainBodyTypeSelector(ChenileExchange exchange) {
        ChenileServiceDefinition sd = exchange.getServiceDefinition();
        OperationDefinition od = exchange.getOperationDefinition();
        if (od.getBodyTypeSelector() != null)
            return od.getBodyTypeSelector();
        else
            return sd.getBodyTypeSelector();
    }

    private void setDefaultBodyType(ChenileExchange exchange) {
        OperationDefinition od = exchange.getOperationDefinition();
        // Start with the operation's configured input. It represents the intended request
        // model and can be more specific than the Java method's parameter type. For example,
        // a workflow method may accept StateEntity while this operation is configured for Issue.
        Type inputType = od.getInput();
        if (od.getParams() != null) {
            // ParamDefinition preserves the complete reflective Type, while operation.input
            // is only a Class. The BODY parameter can therefore restore generic information
            // that Class cannot represent, such as List<Payload>.
            Type bodyParameterType = od.getParams().stream()
                    .filter(param -> param.getType() == HttpBindingType.BODY)
                    .map(param -> param.getParamType())
                    .filter(type -> type != null)
                    .findFirst()
                    .orElse(null);
            if (bodyParameterType != null) {
                Class<?> bodyRawType = ChenileTypeUtils.toRawClass(bodyParameterType);
                Class<?> operationInputType = od.getInput();
                // Use parameter metadata when it adds detail to the same input type, or when
                // operation.input is absent/defaulted. If the raw types differ, retain the
                // operation's explicit model rather than selecting a different method-parameter
                // type, which might be abstract or otherwise unsuitable for deserialization.
                if (operationInputType == null
                        || operationInputType == String.class
                        || operationInputType.equals(bodyRawType)) {
                    inputType = bodyParameterType;
                }
            }
        }
        if (inputType != null) {
            TypeReference<?> ref = convertTypeToTypeReference(inputType);
            exchange.setBodyType(ref);
        }
    }

    public static TypeReference<?> convertClassToTypeReference(Class<?> clazz) {
        return convertTypeToTypeReference(clazz);
    }

    public static TypeReference<?> convertTypeToTypeReference(Type type) {
        return new TypeReference<Object>() {
            @Override
            public Type getType() {
                return type;
            }
        };
    }
}
