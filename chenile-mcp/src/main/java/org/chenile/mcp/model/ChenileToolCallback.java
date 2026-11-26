package org.chenile.mcp.model;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.chenile.base.response.GenericResponse;
import org.chenile.core.context.ChenileExchange;
import org.chenile.core.context.ContextContainer;
import org.chenile.core.context.HeaderUtils;
import org.chenile.core.entrypoint.ChenileEntryPoint;
import org.chenile.core.model.ChenileServiceDefinition;
import org.chenile.core.model.HttpBindingType;
import org.chenile.core.model.OperationDefinition;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.server.McpSyncServerExchange;
import org.chenile.mcp.constants.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.mcp.McpToolUtils;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.execution.DefaultToolCallResultConverter;
import org.springframework.ai.tool.execution.ToolCallResultConverter;
import org.springframework.ai.tool.execution.ToolExecutionException;
import org.springframework.ai.tool.metadata.ToolMetadata;
import org.springframework.ai.util.json.schema.JsonSchemaGenerator;
import org.springframework.ai.util.json.schema.JsonSchemaUtils;

import java.lang.reflect.Type;
import java.util.List;
import java.util.Map;

/**
 * The MCP transport adapter. Turns an MCP tool call into a {@link ChenileExchange} and runs it through
 * {@link ChenileEntryPoint}, so a tool call passes through the chenile-highway exactly like an HTTP request:
 * header validation, pre/post processors, transformation, service selection and the service interceptors.
 * <p>Each tool parameter is bound to the exchange by its {@link HttpBindingType}: the BODY parameter is passed
 * as JSON and typed by the highway's transformer (and body type selectors), HEADER parameters become headers and
 * a HEADERS parameter is merged into the headers. Polymorph fixed values are bound the same way.</p>
 */
public class ChenileToolCallback implements ToolCallback {
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    static Logger logger = LoggerFactory.getLogger(ChenileToolCallback.class);

    private final ToolDefinition toolDefinition;
    private final ToolMetadata toolMetadata;
    private final ChenileEntryPoint chenileEntryPoint;
    private final ContextContainer contextContainer;
    private final ChenileServiceDefinition serviceDefinition;
    private final OperationDefinition operationDefinition;
    private final List<ChenileToolParameter> parameters;
    private final ToolCallResultConverter toolCallResultConverter;

    public ChenileToolCallback(ToolDefinition toolDefinition,
                               ToolMetadata toolMetadata,
                               ChenileEntryPoint chenileEntryPoint,
                               ContextContainer contextContainer,
                               ChenileServiceDefinition serviceDefinition,
                               OperationDefinition operationDefinition,
                               List<ChenileToolParameter> parameters) {
        this.toolDefinition = toolDefinition;
        this.toolMetadata = toolMetadata;
        this.chenileEntryPoint = chenileEntryPoint;
        this.contextContainer = contextContainer;
        this.serviceDefinition = serviceDefinition;
        this.operationDefinition = operationDefinition;
        this.parameters = List.copyOf(parameters);
        this.toolCallResultConverter = new DefaultToolCallResultConverter();
    }

    @Override
    public ToolDefinition getToolDefinition() {
        return toolDefinition;
    }

    @Override
    public ToolMetadata getToolMetadata() {
        return toolMetadata;
    }

    @Override
    public String call(String toolInput) {
        return call(toolInput, null);
    }

    @Override
    public String call(String toolInput, ToolContext toolContext) {
        ChenileExchange exchange = makeExchange(toolInput, toolContext);
        ContextContainer.ContextSnapshot parentContext = contextContainer.snapshot();
        try {
            chenileEntryPoint.execute(exchange);
        } finally {
            contextContainer.restore(parentContext);
        }
        if (exchange.getException() != null) {
            throw new ToolExecutionException(toolDefinition,
                    new RuntimeException(errorMessage(exchange), exchange.getException()));
        }
        return toolCallResultConverter.convert(payload(exchange.getResponse()), null);
    }

    private ChenileExchange makeExchange(String toolInput, ToolContext toolContext) {
        JsonNode inputNode = readInput(toolInput);
        ChenileExchange exchange = new ChenileExchange();
        exchange.setServiceDefinition(serviceDefinition);
        exchange.setOperationDefinition(operationDefinition);
        copyCallerHeaders(exchange, toolContext);
        exchange.setHeader(HeaderUtils.ENTRY_POINT, Constants.MCP_ENTRY_POINT);
        exchange.setHeader(HeaderUtils.ENTRY_POINT_SUB_TYPE, toolDefinition.name());
        for (ChenileToolParameter parameter : parameters) {
            JsonNode valueNode = parameter.fixedValue() != null
                    ? OBJECT_MAPPER.valueToTree(parameter.fixedValue())
                    : inputNode.get(parameter.name());
            bind(exchange, parameter, valueNode);
        }
        return exchange;
    }

    /**
     * Copies the headers of the HTTP request that carried the tool call (captured by
     * {@link org.chenile.mcp.transport.ChenileMcpHeaderExtractor}) into the exchange. They are copied before the
     * entry point headers and the tool parameters, so a caller cannot override those.
     */
    private void copyCallerHeaders(ChenileExchange exchange, ToolContext toolContext) {
        if (toolContext == null) return;
        Object exchangeOrContext = toolContext.getContext().get(McpToolUtils.TOOL_CONTEXT_MCP_EXCHANGE_KEY);
        McpTransportContext transportContext = null;
        if (exchangeOrContext instanceof McpSyncServerExchange serverExchange) {
            transportContext = serverExchange.transportContext();
        } else if (exchangeOrContext instanceof McpTransportContext context) {
            transportContext = context;
        }
        if (transportContext == null) return;
        if (transportContext.get(Constants.MCP_TRANSPORT_HEADERS) instanceof Map<?, ?> headers) {
            headers.forEach((name, value) -> exchange.setHeader(String.valueOf(name), value));
        }
    }

    private JsonNode readInput(String toolInput) {
        if (toolInput == null || toolInput.isBlank()) {
            return OBJECT_MAPPER.createObjectNode();
        }
        try {
            return OBJECT_MAPPER.readTree(toolInput);
        } catch (Exception e) {
            throw new ToolExecutionException(toolDefinition, e);
        }
    }

    private void bind(ChenileExchange exchange, ChenileToolParameter parameter, JsonNode valueNode) {
        if (valueNode == null || valueNode.isNull()) {
            return;
        }
        HttpBindingType binding = parameter.binding() == null ? HttpBindingType.BODY : parameter.binding();
        switch (binding) {
            case BODY -> exchange.setBody(valueNode.isTextual() ? valueNode.asText() : valueNode.toString());
            case HEADER -> exchange.setHeader(parameter.name(), asHeaderValue(valueNode));
            case HEADERS -> valueNode.fields().forEachRemaining(entry ->
                    exchange.setHeader(entry.getKey(), asHeaderValue(entry.getValue())));
            default -> throw new ToolExecutionException(toolDefinition,
                    new IllegalArgumentException("Binding " + binding + " is not supported by MCP for parameter "
                            + parameter.name()));
        }
    }

    private String asHeaderValue(JsonNode node) {
        return node.isValueNode() ? node.asText() : node.toString();
    }

    private Object payload(Object response) {
        if (response instanceof GenericResponse<?> genericResponse) {
            return genericResponse.getData();
        }
        return response;
    }

    private String errorMessage(ChenileExchange exchange) {
        Object response = exchange.getResponse();
        if (response != null) {
            try {
                return OBJECT_MAPPER.writeValueAsString(response);
            } catch (Exception e) {
                logger.debug("Unable to serialize the error response of tool {}", toolDefinition.name(), e);
            }
        }
        return exchange.getException().getMessage();
    }

    public static String buildInputSchema(List<ChenileToolParameter> parameters) {
        ObjectNode root = OBJECT_MAPPER.createObjectNode();
        root.put("type", "object");
        ObjectNode properties = root.putObject("properties");
        for (ChenileToolParameter parameter : parameters) {
            if (parameter.fixedValue() != null) {
                continue;
            }
            JsonNode schemaNode;
            try {
                if (parameter.schema() != null && !parameter.schema().isBlank()) {
                    schemaNode = OBJECT_MAPPER.readTree(parameter.schema());
                } else {
                    Type parameterType = parameter.type() == null ? Object.class : parameter.type().getType();
                    logger.info("Parameter type = {}",parameterType);
                    schemaNode = OBJECT_MAPPER.readTree(JsonSchemaGenerator.generateForType(parameterType));
                }
            } catch (Exception e) {
                throw new RuntimeException("Error generating schema for " + parameter.name(), e);
            }
            if (parameter.description() != null && !parameter.description().isBlank()
                    && schemaNode instanceof ObjectNode schemaObject) {
                schemaObject.put("description", parameter.description());
            }
            properties.set(parameter.name(), schemaNode);
        }
        removeRequiredFields(root);
        logger.info("Generating input Schema = {}",root.toPrettyString());
        return JsonSchemaUtils.ensureValidInputSchema(root.toString());
    }

    /**
     * By default all fields are marked as required. We need to remove that from the schema manually
     * @param node
     */
    private static void removeRequiredFields(JsonNode node) {
        if (node == null) {
            return;
        }
        if (node instanceof ObjectNode objectNode) {
            objectNode.remove("required");
            objectNode.fields().forEachRemaining(entry -> removeRequiredFields(entry.getValue()));
            return;
        }
        if (node.isArray()) {
            node.forEach(ChenileToolCallback::removeRequiredFields);
        }
    }

    public record ChenileToolParameter(String name, String description, TypeReference<?> type, String schema,
                                       Object fixedValue, HttpBindingType binding) {
    }
}
