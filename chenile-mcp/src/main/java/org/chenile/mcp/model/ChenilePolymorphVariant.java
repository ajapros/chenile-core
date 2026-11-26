package org.chenile.mcp.model;

import tools.jackson.core.type.TypeReference;

import java.util.Map;

/**
 * Describes each polymorph variant for a given operation in a given service. <br/>
 * Let us say we have a service "foo" and an operation bar(String id, String type,Object payload)<br/>
 * The type parameter above can take values "abc" and "def"<br/>
 * If type == "abc" then the payload must be of type AbcPayload else it must be DefPayload <br/>
 * The PolymorphProvider must return two PolymorphVariants - let us call them "variant1" and "variant2"<br/>
 * "variant1" will have fixed value for type as "abc" and "variant2" will have fixed value for type as "def"<br/>
 * variant1 payload will have parameterType as "AbcPayload". variant2 payload will have parameterType as "DefPayload" <br/>
 * Alternately, it is possible that we can return a payload schema for variant1 instead of payload type.<br/>
 * Both schema and type are not allowed for the same parameter. This class guards against that. <br/>
 * @param nameSuffix - name suffix for the variant. This will be appended to the tool name.
 * @param description - description of the variant1. This must be sufficient to invoke the tool
 * @param parameterTypes - types of each of the parameter. If a parameter does not have a type it must have schema
 * @param parameterSchemas - in case a parameter is not of concrete type, the schema (useful for map parameters)- this is an alternative to parameter type
 * @param parameterDescriptions - detailed description of each parameter if available.
 * @param fixedParameterValues - This is the only allowed value for the parameter for this variant. See the example given
 */
public record ChenilePolymorphVariant(
        String nameSuffix,
        String description,
        Map<String, TypeReference<?>> parameterTypes,
        Map<String, String> parameterSchemas,
        Map<String, String> parameterDescriptions,
        Map<String, Object> fixedParameterValues) {

    public ChenilePolymorphVariant {
        parameterTypes = parameterTypes == null ? Map.of() : Map.copyOf(parameterTypes);
        parameterSchemas = parameterSchemas == null ? Map.of() : Map.copyOf(parameterSchemas);
        parameterDescriptions = parameterDescriptions == null ? Map.of() : Map.copyOf(parameterDescriptions);
        fixedParameterValues = fixedParameterValues == null ? Map.of() : Map.copyOf(fixedParameterValues);
        for (String parameterName : parameterTypes.keySet()) {
            if (parameterSchemas.containsKey(parameterName)) {
                throw new IllegalArgumentException("Polymorph variant cannot define both type and schema for parameter "
                        + parameterName);
            }
        }
    }
}
