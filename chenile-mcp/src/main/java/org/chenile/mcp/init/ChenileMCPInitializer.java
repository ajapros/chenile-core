package org.chenile.mcp.init;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.chenile.core.context.ContextContainer;
import org.chenile.core.entrypoint.ChenileEntryPoint;
import org.chenile.core.model.ChenileConfiguration;
import org.chenile.core.model.ChenileServiceDefinition;
import org.chenile.core.model.HttpBindingType;
import org.chenile.core.model.OperationDefinition;
import org.chenile.core.model.ParamDefinition;
import org.chenile.core.util.MethodUtils;
import org.chenile.mcp.model.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.definition.DefaultToolDefinition;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.metadata.ToolMetadata;
import org.springframework.ai.tool.method.MethodToolCallback;
import org.springframework.beans.factory.InitializingBean;
import tools.jackson.core.type.TypeReference;

import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

/**
 * Detects the {@link ChenileMCP} annotated services and operations in the Chenile configuration and
 * exposes them as MCP tools. Each tool is a {@link ChenileToolCallback}, which invokes the operation through
 * the Chenile entry point so that MCP calls pass through the chenile-highway like every other transport.
 */

public class ChenileMCPInitializer implements ToolCallbackProvider, InitializingBean {
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    Logger logger = LoggerFactory.getLogger(ChenileMCPInitializer.class);

    final ChenileConfiguration chenileConfiguration;
    private final ChenileEntryPoint chenileEntryPoint;
    private final ContextContainer contextContainer;

    private final Map<String, ChenilePolymorphProvider> polymorphProviderMap;

    private final List<ToolCallback> toolCallbacks = new ArrayList<>();
    final boolean chenileMcpEnabled;

    public ChenileMCPInitializer(boolean enabled, ChenileConfiguration chenileConfiguration, Map<String,
            ChenilePolymorphProvider> polymorphProviderMap, ChenileEntryPoint chenileEntryPoint,
                                 ContextContainer contextContainer){
        this.chenileConfiguration = chenileConfiguration;
        this.chenileEntryPoint = chenileEntryPoint;
        this.contextContainer = contextContainer;
        this.chenileMcpEnabled = enabled;
        this.polymorphProviderMap = polymorphProviderMap;
    }

    @Override
    public void afterPropertiesSet() throws Exception {
        if (!chenileMcpEnabled) {
            logger.info("Chenile MCP is disabled. Skipping MCP tool registration.");
            return;
        }
        logger.info("Starting the Chenile MCP ecosystem");
        toolCallbacks.clear();
        for (ChenileServiceDefinition serviceDefinition : chenileConfiguration.getServices().values()) {
            ChenileMCP serviceMcp = serviceDefinition.getExtensionAsAnnotation(ChenileMCP.class);
            for (OperationDefinition operationDefinition : serviceDefinition.getOperations()) {
                ChenileMCP operationMcp = operationDefinition.getExtensionAsAnnotation(ChenileMCP.class);
                if (serviceMcp == null && operationMcp == null) {
                    continue;
                }
                ChenileMCP effectiveMcp = (operationMcp != null)? operationMcp: serviceMcp;
                ChenilePolymorph polymorph = operationDefinition.getExtensionAsAnnotation(ChenilePolymorph.class);
                if (polymorph == null) {
                    registerAsMCP(serviceDefinition, operationDefinition, effectiveMcp, null);
                    continue;
                }
                ChenilePolymorphProvider provider =
                        polymorphProviderMap.get(polymorph.value());
                List<ChenilePolymorphVariant> variants = provider.getVariants(serviceDefinition, operationDefinition);
                if (variants == null || variants.isEmpty()) {
                    logger.warn("No polymorph variants returned for {}.{} from {}",
                            serviceDefinition.getId(), operationDefinition.getName(), polymorph.value());
                    continue;
                }
                for (ChenilePolymorphVariant variant : variants) {
                    registerAsMCP(serviceDefinition, operationDefinition, effectiveMcp, variant);
                }
            }
        }
    }

    private void registerAsMCP(ChenileServiceDefinition serviceDefinition,
                                     OperationDefinition operationDefinition,
                                     ChenileMCP chenileMCP,
                                     ChenilePolymorphVariant polymorphVariant) {
        if (hasMultiPartParams(operationDefinition)) {
            logger.warn("Skipping MCP tool {}.{} because MCP cannot carry multi-part parameters",
                    serviceDefinition.getId(), operationDefinition.getName());
            return;
        }
        // The method is used only to describe the tool (its return type). Invocation goes through the
        // Chenile entry point, never directly to the service bean.
        Object serviceReference = serviceDefinition.getServiceReference();
        Method method = serviceReference == null ? operationDefinition.getMethod()
                : resolveMethod(operationDefinition, serviceReference);
        if (method == null) {
            logger.warn("Skipping MCP tool {}.{} because no method was resolved for the operation",
                    serviceDefinition.getId(), operationDefinition.getName());
            return;
        }
        List<ChenileToolCallback.ChenileToolParameter> toolParameters =
                buildToolParameters(operationDefinition, polymorphVariant);

        ToolDefinition toolDefinition = ToolDefinition.builder()
                .name(computeToolName(serviceDefinition, operationDefinition, chenileMCP, polymorphVariant))
                .description(computeToolDescription(serviceDefinition, operationDefinition, chenileMCP,
                        polymorphVariant, method))
                .inputSchema(ChenileToolCallback.buildInputSchema(toolParameters))
                .build();
        ToolMetadata toolMetadata = ToolMetadata.builder().returnDirect(false).build();
        toolCallbacks.add(new ChenileToolCallback(toolDefinition, toolMetadata, chenileEntryPoint, contextContainer,
                serviceDefinition, operationDefinition, toolParameters));
        logger.info("Registered MCP tool {} for Chenile operation {}.{}",
                toolDefinition.name(), serviceDefinition.getId(), operationDefinition.getName());
    }

    private boolean hasMultiPartParams(OperationDefinition operationDefinition) {
        return operationDefinition.getParams().stream()
                .anyMatch(paramDefinition -> paramDefinition.getType() == HttpBindingType.MULTI_PART);
    }

    private Method resolveMethod(OperationDefinition operationDefinition,
                                 Object serviceReference) {
        Method method = operationDefinition.getMethod();
        if (method != null && method.getDeclaringClass().isAssignableFrom(serviceReference.getClass())) {
            return method;
        }
        return MethodUtils.computeMethod(serviceReference.getClass(), operationDefinition);
    }

    private String computeToolName(ChenileServiceDefinition serviceDefinition,
                                   OperationDefinition operationDefinition,
                                   ChenileMCP chenileMCP,
                                   ChenilePolymorphVariant polymorphVariant) {
        String basename;
        if (chenileMCP != null && !chenileMCP.name().isBlank()) {
            basename = chenileMCP.name();
        }else
            basename = serviceDefinition.getId() + "_" + operationDefinition.getName();
        if (polymorphVariant == null || polymorphVariant.nameSuffix() == null || polymorphVariant.nameSuffix().isBlank()) {
                return basename;
        }
        return basename + "_" + polymorphVariant.nameSuffix();
    }

    private String computeToolDescription(ChenileServiceDefinition serviceDefinition,
                                          OperationDefinition operationDefinition,
                                          ChenileMCP chenileMCP,
                                          ChenilePolymorphVariant polymorphVariant,
                                          Method method) {
        if (polymorphVariant != null && polymorphVariant.description() != null &&
                !polymorphVariant.description().isBlank()) {
            return augmentDescription(polymorphVariant.description(), operationDefinition, polymorphVariant, method);
        }
        if (chenileMCP != null && !chenileMCP.description().isBlank()) {
            return augmentDescription(chenileMCP.description(), operationDefinition, polymorphVariant, method);
        }
        if (operationDefinition.getDescription() != null && !operationDefinition.getDescription().isBlank()) {
            return augmentDescription(operationDefinition.getDescription(), operationDefinition, polymorphVariant, method);
        }
        return augmentDescription("Chenile service " + serviceDefinition.getId() + " operation " +
                operationDefinition.getName(), operationDefinition, polymorphVariant, method);
    }

    private String augmentDescription(String description,
                                      OperationDefinition operationDefinition,
                                      ChenilePolymorphVariant polymorphVariant,
                                      Method method) {
        StringBuilder sb = new StringBuilder(description);
        String parameterSummary = buildParameterSummary(operationDefinition, polymorphVariant);
        if (!parameterSummary.isEmpty()) {
            sb.append(parameterSummary);
        }
        String fixedParameterSummary = buildFixedParameterSummary(polymorphVariant);
        if (!fixedParameterSummary.isEmpty()) {
            sb.append(fixedParameterSummary);
        }
        String returnValueSummary = buildReturnValueSummary(method);
        if (!returnValueSummary.isEmpty()) {
            sb.append(returnValueSummary);
        }
        return sb.toString();
    }

    private String buildParameterSummary(OperationDefinition operationDefinition,
                                         ChenilePolymorphVariant polymorphVariant) {
        if (operationDefinition.getParams() == null || operationDefinition.getParams().isEmpty()) {
            return "";
        }
        Map<String, Object> fixedValues = polymorphVariant == null ? Map.of() : polymorphVariant.fixedParameterValues();
        Map<String, TypeReference<?>> parameterTypes = polymorphVariant == null ? Map.of() : polymorphVariant.parameterTypes();
        Map<String, String> parameterDescriptions =
                polymorphVariant == null ? Map.of() : polymorphVariant.parameterDescriptions();
        StringJoiner joiner = new StringJoiner(", ", " Parameters: ", "");
        for (ParamDefinition paramDefinition : operationDefinition.getParams()) {
            if (fixedValues.containsKey(paramDefinition.getName())) {
                continue;
            }
            StringBuilder part = new StringBuilder(paramDefinition.getName())
                    .append(" [").append(paramDefinition.getType()).append("]");
            TypeReference<?> effectiveType = parameterTypes.get(paramDefinition.getName());
            if (effectiveType == null && paramDefinition.getParamType() != null) {
                effectiveType = typeReferenceOf(paramDefinition.getParamType());
            }
            if (effectiveType != null) {
                part.append(" ").append(typeDisplayName(effectiveType));
            }
            String effectiveDescription = effectiveParameterDescription(paramDefinition, parameterDescriptions);
            if (effectiveDescription != null && !effectiveDescription.isBlank()) {
                part.append(" ").append(effectiveDescription);
            }
            joiner.add(part.toString());
        }
        return joiner.toString();
    }

    private String buildFixedParameterSummary(ChenilePolymorphVariant polymorphVariant) {
        if (polymorphVariant == null || polymorphVariant.fixedParameterValues().isEmpty()) {
            return "";
        }
        StringJoiner joiner = new StringJoiner(", ", " Fixed values: ", "");
        for (Map.Entry<String, Object> entry : polymorphVariant.fixedParameterValues().entrySet()) {
            joiner.add(entry.getKey() + "=" + entry.getValue());
        }
        return joiner.toString();
    }

    private String buildReturnValueSummary(Method method) {
        if (method == null || method.getGenericReturnType() == null) {
            return "";
        }
        return " Returns: " + typeDisplayName(typeReferenceOf(method.getGenericReturnType()));
    }

    private List<ChenileToolCallback.ChenileToolParameter> buildToolParameters(
            OperationDefinition operationDefinition,
            ChenilePolymorphVariant polymorphVariant) {
        Map<String, TypeReference<?>> parameterTypes = polymorphVariant == null ? Map.of() : polymorphVariant.parameterTypes();
        Map<String, String> parameterSchemas = polymorphVariant == null ? Map.of() : polymorphVariant.parameterSchemas();
        Map<String, String> parameterDescriptions =
                polymorphVariant == null ? Map.of() : polymorphVariant.parameterDescriptions();
        Map<String, Object> fixedValues = polymorphVariant == null ? Map.of() : polymorphVariant.fixedParameterValues();
        List<ChenileToolCallback.ChenileToolParameter> toolParameters = new ArrayList<>();
        for (ParamDefinition paramDefinition : operationDefinition.getParams()) {
            TypeReference<?> effectiveType = parameterTypes.get(paramDefinition.getName());
            String explicitSchema = parameterSchemas.get(paramDefinition.getName());
            if (effectiveType == null && paramDefinition.getParamType() != null) {
                effectiveType = typeReferenceOf(paramDefinition.getParamType());
            }
            if (effectiveType == null && operationDefinition.getInput() != null) {
                effectiveType = typeReferenceOf(operationDefinition.getInput());
            }
            if (!schemaCompatibleWithType(explicitSchema, effectiveType)) {
                effectiveType = null;
            }
            logger.info("Creating effective type for {} is {}. Param type is {}",
                    operationDefinition.getName(),effectiveType,paramDefinition.getParamType());
            toolParameters.add(new ChenileToolCallback.ChenileToolParameter(
                    paramDefinition.getName(),
                    effectiveParameterDescription(paramDefinition, parameterDescriptions),
                    toJackson2(effectiveType),
                    explicitSchema,
                    fixedValues.get(paramDefinition.getName()),
                    paramDefinition.getType()
            ));
        }
        return toolParameters;
    }

    private String effectiveParameterDescription(ParamDefinition paramDefinition,
                                                 Map<String, String> parameterDescriptions) {
        String variantDescription = parameterDescriptions.get(paramDefinition.getName());
        if (variantDescription != null && !variantDescription.isBlank()) {
            return variantDescription;
        }
        return paramDefinition.getDescription();
    }

    /**
     * Converts a Jackson 3 TypeReference to a Jackson 2 TypeReference
     */
    public static <T> com.fasterxml.jackson.core.type.TypeReference<T> toJackson2(
            tools.jackson.core.type.TypeReference<T> jackson3Ref) {
        if (jackson3Ref == null) {
            return null;
        }

        // Extract the underlying java.lang.reflect.Type
        final java.lang.reflect.Type type = jackson3Ref.getType();

        // Wrap it in a Jackson 2 TypeReference anonymous subclass
        return new com.fasterxml.jackson.core.type.TypeReference<T>() {
            @Override
            public java.lang.reflect.Type getType() {
                return type;
            }

            @Override
            public String toString() {
                return type.getTypeName();
            }
        };
    }

    private boolean schemaCompatibleWithType(String explicitSchema, TypeReference<?> effectiveType) {
        if (explicitSchema == null || explicitSchema.isBlank() || effectiveType == null) {
            return true;
        }
        try {
            JsonNode schemaNode = OBJECT_MAPPER.readTree(explicitSchema);
            String schemaType = schemaNode.path("type").asText(null);
            if (schemaType == null || schemaType.isBlank()) {
                return true;
            }
            Class<?> rawClass = rawClass(effectiveType.getType());
            return switch (schemaType) {
                case "object" -> !isScalarType(rawClass) && !isArrayLike(rawClass);
                case "array" -> isArrayLike(rawClass);
                case "string" -> CharSequence.class.isAssignableFrom(rawClass)
                        || rawClass == Character.class || rawClass == char.class;
                case "integer", "number" -> Number.class.isAssignableFrom(rawClass)
                        || rawClass.isPrimitive() && rawClass != boolean.class && rawClass != char.class;
                case "boolean" -> rawClass == Boolean.class || rawClass == boolean.class;
                default -> true;
            };
        } catch (Exception e) {
            logger.warn("Unable to validate explicit schema compatibility. Falling back to inferred type.", e);
            return true;
        }
    }

    private TypeReference<?> typeReferenceOf(Type type) {
        return new TypeReference<>() {
            @Override
            public Type getType() {
                return type;
            }
            @Override
            public String toString() {
                return type.getTypeName();
            }
        };
    }

    private Class<?> rawClass(Type type) {
        if (type instanceof Class<?> clazz) {
            return clazz;
        }
        if (type instanceof ParameterizedType parameterizedType
                && parameterizedType.getRawType() instanceof Class<?> clazz) {
            return clazz;
        }
        return Object.class;
    }

    private boolean isArrayLike(Class<?> rawClass) {
        return rawClass.isArray() || Iterable.class.isAssignableFrom(rawClass);
    }

    private boolean isScalarType(Class<?> rawClass) {
        return rawClass.isPrimitive()
                || CharSequence.class.isAssignableFrom(rawClass)
                || Number.class.isAssignableFrom(rawClass)
                || rawClass == Boolean.class
                || rawClass == Character.class;
    }

    private String typeDisplayName(TypeReference<?> typeReference) {
        Type type = typeReference.getType();
        if (type instanceof Class<?> clazz) {
            return clazz.getSimpleName();
        }
        if (type instanceof ParameterizedType parameterizedType) {
            return parameterizedType.getTypeName();
        }
        return type.getTypeName();
    }

    @Override
    public ToolCallback[] getToolCallbacks() {
        return toolCallbacks.toArray(ToolCallback[]::new);
    }


}
