package org.chenile.core.polymorph;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.lang.reflect.Type;
import java.util.List;
import java.util.Map;

/**
 * One variant of a polymorphic operation. Let us say a service "foo" has an operation
 * <code>bar(String id, String type, Object payload)</code> where type "abc" needs an AbcPayload and type "def" a
 * DefPayload. The provider returns two variants: the first fixes type to "abc" and gives the payload the type
 * AbcPayload, the second fixes type to "def" with DefPayload.
 *
 * @param name                  the variant's complete, canonical name, used unchanged by MCP, OpenAPI and the
 *                              registry. See {@link ChenilePolymorphProvider#variantName}.
 * @param description           a description sufficient to invoke the variant. Defaults to the operation's
 *                              description when blank.
 * @param parameterTypes        the type of each parameter that differs from the operation's own declaration.
 * @param parameterSchemas      a JSON schema for a parameter that has no concrete type (an alternative to a type;
 *                              both are not allowed for the same parameter).
 * @param parameterDescriptions a description of each parameter, where available.
 * @param fixedParameterValues  the only allowed value of a parameter for this variant. These values select the
 *                              variant of a request: a path variable or header with that value.
 * @param bodyDiscriminator     for subclass polymorphism, the top-level body field and value that select this
 *                              variant. Null otherwise.
 * @param authorities           the authorities needed to invoke this variant. Empty means the operation's own
 *                              authorities apply.
 */
public record ChenilePolymorphVariant(
        String name,
        String description,
        @JsonIgnore Map<String, Type> parameterTypes,
        Map<String, String> parameterSchemas,
        Map<String, String> parameterDescriptions,
        Map<String, Object> fixedParameterValues,
        BodyDiscriminator bodyDiscriminator,
        List<String> authorities) {

    /** The top-level body field and the value of it that select a variant. */
    public record BodyDiscriminator(String field, String value) {
    }

    public ChenilePolymorphVariant {
        parameterTypes = parameterTypes == null ? Map.of() : Map.copyOf(parameterTypes);
        parameterSchemas = parameterSchemas == null ? Map.of() : Map.copyOf(parameterSchemas);
        parameterDescriptions = parameterDescriptions == null ? Map.of() : Map.copyOf(parameterDescriptions);
        fixedParameterValues = fixedParameterValues == null ? Map.of() : Map.copyOf(fixedParameterValues);
        authorities = authorities == null ? List.of() : List.copyOf(authorities);
        for (String parameterName : parameterTypes.keySet()) {
            if (parameterSchemas.containsKey(parameterName)) {
                throw new IllegalArgumentException("Polymorph variant cannot define both type and schema for parameter "
                        + parameterName);
            }
        }
    }

    /** A variant selected by fixed parameter values only, with no body discriminator and no authorities of its own. */
    public ChenilePolymorphVariant(String name, String description, Map<String, Type> parameterTypes,
                                   Map<String, String> parameterSchemas, Map<String, String> parameterDescriptions,
                                   Map<String, Object> fixedParameterValues) {
        this(name, description, parameterTypes, parameterSchemas, parameterDescriptions, fixedParameterValues,
                null, List.of());
    }

    /** A copy of this variant with another description. */
    public ChenilePolymorphVariant withDescription(String newDescription) {
        return new ChenilePolymorphVariant(name, newDescription, parameterTypes, parameterSchemas,
                parameterDescriptions, fixedParameterValues, bodyDiscriminator, authorities);
    }
}
