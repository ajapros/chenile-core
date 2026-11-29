package org.chenile.mcp.init;

import org.chenile.core.context.ContextContainer;
import org.chenile.core.entrypoint.ChenileEntryPoint;
import org.chenile.core.init.ChenilePolymorphInitializer;
import org.chenile.core.model.ChenileConfiguration;
import org.chenile.core.model.ChenileServiceDefinition;
import org.chenile.core.model.HttpBindingType;
import org.chenile.core.model.OperationDefinition;
import org.chenile.core.model.ParamDefinition;
import org.chenile.core.polymorph.ChenilePolymorphVariant;
import org.chenile.core.schema.ChenileJsonSchemaGenerator;
import org.chenile.core.util.MethodUtils;
import org.chenile.mcp.model.ChenileMCP;
import org.chenile.mcp.model.ChenileToolCallback;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.definition.DefaultToolDefinition;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.metadata.ToolMetadata;
import org.springframework.ai.util.json.schema.JsonSchemaUtils;
import org.springframework.ai.tool.method.MethodToolCallback;
import org.springframework.beans.factory.InitializingBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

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
 * <p>Names, descriptions and polymorph variants are resolved by chenile-core's
 * {@link ChenilePolymorphInitializer}: a plain operation becomes one tool named by its contract name, and a
 * polymorphic operation becomes one tool per variant, named by the variant.</p>
 */

public class ChenileMCPInitializer implements ToolCallbackProvider, InitializingBean {
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    Logger logger = LoggerFactory.getLogger(ChenileMCPInitializer.class);

    final ChenileConfiguration chenileConfiguration;
    private final ChenileEntryPoint chenileEntryPoint;
    private final ContextContainer contextContainer;

    private final ChenilePolymorphInitializer polymorphInitializer;
    private final ChenileJsonSchemaGenerator schemaGenerator;

    private final List<ToolCallback> toolCallbacks = new ArrayList<>();
    final boolean chenileMcpEnabled;

    public ChenileMCPInitializer(boolean enabled, ChenileConfiguration chenileConfiguration,
                                 ChenilePolymorphInitializer polymorphInitializer,
                                 ChenileJsonSchemaGenerator schemaGenerator, ChenileEntryPoint chenileEntryPoint,
                                 ContextContainer contextContainer){
        this.chenileConfiguration = chenileConfiguration;
        this.chenileEntryPoint = chenileEntryPoint;
        this.contextContainer = contextContainer;
        this.chenileMcpEnabled = enabled;
        this.polymorphInitializer = polymorphInitializer;
        this.schemaGenerator = schemaGenerator;
    }

    @Override
    public void afterPropertiesSet() throws Exception {
        if (!chenileMcpEnabled) {
            logger.info("Chenile MCP is disabled. Skipping MCP tool registration.");
            return;
        }
        logger.info("Starting the Chenile MCP ecosystem");
        polymorphInitializer.initialize();
        toolCallbacks.clear();
        for (ChenileServiceDefinition serviceDefinition : chenileConfiguration.getServices().values()) {
            boolean serviceMcp = serviceDefinition.getExtensionAsAnnotation(ChenileMCP.class) != null;
            for (OperationDefinition operationDefinition : serviceDefinition.getOperations()) {
                if (!serviceMcp && operationDefinition.getExtensionAsAnnotation(ChenileMCP.class) == null) {
                    continue;
                }
                List<ChenilePolymorphVariant> variants = operationDefinition.getVariants();
                if (operationDefinition.getPolymorphProvider() == null) {
                    registerAsMCP(serviceDefinition, operationDefinition, null);
                    continue;
                }
                if (variants.isEmpty()) {
                    logger.warn("No polymorph variants for {}.{}; no MCP tool registered",
                            serviceDefinition.getId(), operationDefinition.getName());
                    continue;
                }
                for (ChenilePolymorphVariant variant : variants) {
                    registerAsMCP(serviceDefinition, operationDefinition, variant);
                }
            }
        }
    }

    private void registerAsMCP(ChenileServiceDefinition serviceDefinition,
                                     OperationDefinition operationDefinition,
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
                .name(polymorphVariant == null ? operationDefinition.getContractName() : polymorphVariant.name())
                .description(augmentDescription(
                        polymorphVariant == null ? operationDefinition.getDescription() : polymorphVariant.description(),
                        operationDefinition, polymorphVariant, method))
                .inputSchema(buildInputSchema(toolParameters))
                .build();
        ToolMetadata toolMetadata = ToolMetadata.builder().returnDirect(false).build();
        toolCallbacks.add(new ChenileToolCallback(toolDefinition, toolMetadata, chenileEntryPoint, contextContainer,
                serviceDefinition, operationDefinition, toolParameters));
        logger.info("Registered MCP tool {} for Chenile operation {}.{}",
                toolDefinition.name(), serviceDefinition.getId(), operationDefinition.getName());
    }

    /**
     * The tool's input schema: one property per parameter that is not fixed by a polymorph variant, from the
     * variant's explicit schema or else from {@link ChenileJsonSchemaGenerator}. Definitions of referenced types are
     * hoisted to the root so that their references resolve, and no field is marked required.
     */
    private String buildInputSchema(List<ChenileToolCallback.ChenileToolParameter> parameters) {
        ObjectNode root = OBJECT_MAPPER.createObjectNode();
        root.put("type", "object");
        ObjectNode properties = root.putObject("properties");
        ObjectNode definitions = OBJECT_MAPPER.createObjectNode();
        for (ChenileToolCallback.ChenileToolParameter parameter : parameters) {
            if (parameter.fixedValue() != null) continue;
            ObjectNode schemaNode = parameterSchema(parameter);
            if (schemaNode.get("$defs") instanceof ObjectNode parameterDefinitions) {
                definitions.setAll(parameterDefinitions);
                schemaNode.remove("$defs");
            }
            if (parameter.description() != null && !parameter.description().isBlank()) {
                schemaNode.put("description", parameter.description());
            }
            properties.set(parameter.name(), schemaNode);
        }
        if (!definitions.isEmpty()) root.set("$defs", definitions);
        removeRequiredFields(root);
        return JsonSchemaUtils.ensureValidInputSchema(root.toString());
    }

    private ObjectNode parameterSchema(ChenileToolCallback.ChenileToolParameter parameter) {
        if (parameter.schema() == null || parameter.schema().isBlank()) {
            return schemaGenerator.generate(parameter.type() == null ? Object.class : parameter.type());
        }
        try {
            return (ObjectNode) OBJECT_MAPPER.readTree(parameter.schema());
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid JSON schema for MCP parameter " + parameter.name(), e);
        }
    }

    /** MCP callers may omit any field, so no "required" lists are published. */
    private void removeRequiredFields(JsonNode node) {
        if (node instanceof ObjectNode objectNode) {
            objectNode.remove("required");
            objectNode.properties().forEach(entry -> removeRequiredFields(entry.getValue()));
            return;
        }
        if (node != null && node.isArray()) node.forEach(this::removeRequiredFields);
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
        Map<String, Type> parameterTypes = polymorphVariant == null ? Map.of() : polymorphVariant.parameterTypes();
        Map<String, String> parameterDescriptions =
                polymorphVariant == null ? Map.of() : polymorphVariant.parameterDescriptions();
        StringJoiner joiner = new StringJoiner(", ", " Parameters: ", "");
        for (ParamDefinition paramDefinition : operationDefinition.getParams()) {
            if (fixedValues.containsKey(paramDefinition.getName())) {
                continue;
            }
            StringBuilder part = new StringBuilder(paramDefinition.getName())
                    .append(" [").append(paramDefinition.getType()).append("]");
            Type effectiveType = parameterTypes.get(paramDefinition.getName());
            if (effectiveType == null) {
                effectiveType = paramDefinition.getParamType();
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
        return " Returns: " + typeDisplayName(method.getGenericReturnType());
    }

    private List<ChenileToolCallback.ChenileToolParameter> buildToolParameters(
            OperationDefinition operationDefinition,
            ChenilePolymorphVariant polymorphVariant) {
        Map<String, Type> parameterTypes = polymorphVariant == null ? Map.of() : polymorphVariant.parameterTypes();
        Map<String, String> parameterSchemas = polymorphVariant == null ? Map.of() : polymorphVariant.parameterSchemas();
        Map<String, String> parameterDescriptions =
                polymorphVariant == null ? Map.of() : polymorphVariant.parameterDescriptions();
        Map<String, Object> fixedValues = polymorphVariant == null ? Map.of() : polymorphVariant.fixedParameterValues();
        List<ChenileToolCallback.ChenileToolParameter> toolParameters = new ArrayList<>();
        for (ParamDefinition paramDefinition : operationDefinition.getParams()) {
            Type effectiveType = parameterTypes.get(paramDefinition.getName());
            String explicitSchema = parameterSchemas.get(paramDefinition.getName());
            if (effectiveType == null) {
                effectiveType = paramDefinition.getParamType();
            }
            if (effectiveType == null) {
                effectiveType = operationDefinition.getInput();
            }
            if (!schemaCompatibleWithType(explicitSchema, effectiveType)) {
                effectiveType = null;
            }
            logger.info("Creating effective type for {} is {}. Param type is {}",
                    operationDefinition.getName(),effectiveType,paramDefinition.getParamType());
            toolParameters.add(new ChenileToolCallback.ChenileToolParameter(
                    paramDefinition.getName(),
                    effectiveParameterDescription(paramDefinition, parameterDescriptions),
                    effectiveType,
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

    private boolean schemaCompatibleWithType(String explicitSchema, Type effectiveType) {
        if (explicitSchema == null || explicitSchema.isBlank() || effectiveType == null) {
            return true;
        }
        try {
            JsonNode schemaNode = OBJECT_MAPPER.readTree(explicitSchema);
            JsonNode typeNode = schemaNode.get("type");
            String schemaType = typeNode == null || !typeNode.isValueNode() ? null : typeNode.asString();
            if (schemaType == null || schemaType.isBlank()) {
                return true;
            }
            Class<?> rawClass = rawClass(effectiveType);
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

    private String typeDisplayName(Type type) {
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
