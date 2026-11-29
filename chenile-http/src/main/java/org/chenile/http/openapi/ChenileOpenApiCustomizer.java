package org.chenile.http.openapi;

import io.swagger.v3.core.util.Json31;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.Discriminator;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import org.chenile.base.exception.ConfigurationException;
import org.chenile.core.errorcodes.ErrorCodes;
import org.chenile.core.init.ChenilePolymorphInitializer;
import org.chenile.core.model.ChenileConfiguration;
import org.chenile.core.model.ChenileServiceDefinition;
import org.chenile.core.model.HttpBindingType;
import org.chenile.core.model.OperationDefinition;
import org.chenile.core.model.ParamDefinition;
import org.chenile.core.polymorph.ChenilePolymorphVariant;
import org.chenile.core.schema.ChenileJsonSchemaGenerator;
import org.springdoc.core.customizers.OpenApiCustomizer;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Publishes the contract that chenile-core resolved at startup in the OpenAPI document, for every Chenile HTTP
 * operation (controller, annotation or JSON defined):
 * <ul>
 *   <li>the operation id is the operation's contract name and the summary its description. An operation springdoc
 *   did not describe (for example one defined in JSON) is added;</li>
 *   <li>a variant selected by path variables (for example a workflow event or a query name) gets its own path with
 *   those values filled in, named and described by the variant, with the variant's body schema. Such a path must
 *   not collide with an existing operation of the same method and path, or startup fails;</li>
 *   <li>variants selected by headers or by a body field are described on the operation itself: a
 *   <code>oneOf</code> request body (with a <code>discriminator</code> for a body field) and the allowed header
 *   values;</li>
 *   <li>the authorities each variant needs are published as <code>x-chenile-authorities</code>.</li>
 * </ul>
 * Body schemas come from {@link ChenileJsonSchemaGenerator}, so they match the MCP and registry contracts.
 */
public class ChenileOpenApiCustomizer implements OpenApiCustomizer {
	private static final String APPLICATION_JSON = "application/json";
	private static final String AUTHORITIES = "x-chenile-authorities";
	private static final String VARIANT = "x-chenile-variant";
	private static final Pattern PATH_VARIABLE = Pattern.compile("\\{([^}/]+)}");

	private final ChenileConfiguration chenileConfiguration;
	private final ChenileJsonSchemaGenerator schemaGenerator;
	private final ChenilePolymorphInitializer polymorphInitializer;
	private final ObjectMapper objectMapper = new ObjectMapper();

	public ChenileOpenApiCustomizer(ChenileConfiguration chenileConfiguration,
			ChenileJsonSchemaGenerator schemaGenerator, ChenilePolymorphInitializer polymorphInitializer) {
		this.chenileConfiguration = chenileConfiguration;
		this.schemaGenerator = schemaGenerator;
		this.polymorphInitializer = polymorphInitializer;
	}

	@Override
	public void customise(OpenAPI openApi) {
		polymorphInitializer.initialize();
		if (openApi.getPaths() == null) openApi.setPaths(new Paths());
		if (openApi.getComponents() == null) openApi.setComponents(new Components());
		for (ChenileServiceDefinition serviceDefinition : chenileConfiguration.getServices().values()) {
			if (serviceDefinition.getOperations() == null) continue;
			for (OperationDefinition operationDefinition : serviceDefinition.getOperations()) {
				if (operationDefinition.getUrl() == null || operationDefinition.getHttpMethod() == null) continue;
				describe(openApi, operationDefinition);
			}
		}
	}

	private void describe(OpenAPI openApi, OperationDefinition od) {
		PathItem.HttpMethod method = PathItem.HttpMethod.valueOf(od.getHttpMethod().name());
		Set<String> pathVariables = pathVariables(od.getUrl());
		Operation operation = findOrCreateOperation(openApi, od, method, pathVariables);
		operation.operationId(od.getContractName());
		operation.summary(od.getDescription());
		List<ChenilePolymorphVariant> onOperation = new ArrayList<>();
		for (ChenilePolymorphVariant variant : od.getVariants()) {
			Set<String> fixed = variant.fixedParameterValues().keySet();
			if (!fixed.isEmpty() && pathVariables.containsAll(fixed)) {
				addVariantPath(openApi, od, method, operation, variant, pathVariables);
			} else {
				onOperation.add(variant);
			}
		}
		if (!onOperation.isEmpty()) describeVariantsOnOperation(openApi, od, operation, onOperation, pathVariables);
	}

	private Operation findOrCreateOperation(OpenAPI openApi, OperationDefinition od, PathItem.HttpMethod method,
			Set<String> pathVariables) {
		PathItem pathItem = openApi.getPaths().get(od.getUrl());
		if (pathItem != null && pathItem.readOperationsMap().get(method) != null) {
			return pathItem.readOperationsMap().get(method);
		}
		if (pathItem == null) {
			pathItem = new PathItem();
			openApi.getPaths().addPathItem(od.getUrl(), pathItem);
		}
		Operation operation = new Operation().responses(defaultResponses());
		pathVariables.forEach(name -> operation.addParametersItem(pathParameter(name)));
		Schema<?> body = bodySchema(openApi, od, null);
		if (body != null) operation.requestBody(jsonBody(body));
		pathItem.operation(method, operation);
		return operation;
	}

	/** One path per variant selected by path variables, with those variables filled in. */
	private void addVariantPath(OpenAPI openApi, OperationDefinition od, PathItem.HttpMethod method,
			Operation generic, ChenilePolymorphVariant variant, Set<String> pathVariables) {
		String path = od.getUrl();
		for (Map.Entry<String, Object> fixed : variant.fixedParameterValues().entrySet()) {
			path = path.replace("{" + fixed.getKey() + "}", String.valueOf(fixed.getValue()));
		}
		PathItem pathItem = openApi.getPaths().get(path);
		Operation existing = pathItem == null ? null : pathItem.readOperationsMap().get(method);
		if (existing != null) {
			// Describing the same variant again (the document is rebuilt) is fine; anything else is a collision.
			boolean sameVariant = existing.getExtensions() != null
					&& variant.name().equals(existing.getExtensions().get(VARIANT));
			if (sameVariant) return;
			throw new ConfigurationException(ErrorCodes.OPENAPI_PATH_COLLISION.getSubError(),
					new Object[]{method, path, variant.name()});
		}
		if (pathItem == null) {
			pathItem = new PathItem();
			openApi.getPaths().addPathItem(path, pathItem);
		}
		Operation operation = new Operation()
				.operationId(variant.name())
				.summary(variant.description())
				.description(od.getDescription())
				.responses(generic.getResponses() != null ? generic.getResponses() : defaultResponses());
		operation.setTags(generic.getTags());
		operation.addExtension(VARIANT, variant.name());
		if (generic.getParameters() != null) {
			generic.getParameters().stream()
					.filter(parameter -> !variant.fixedParameterValues().containsKey(parameter.getName()))
					.forEach(operation::addParametersItem);
		} else {
			pathVariables.stream()
					.filter(name -> !variant.fixedParameterValues().containsKey(name))
					.forEach(name -> operation.addParametersItem(pathParameter(name)));
		}
		Schema<?> body = bodySchema(openApi, od, variant);
		if (body != null) operation.requestBody(jsonBody(body));
		if (!variant.authorities().isEmpty()) operation.addExtension(AUTHORITIES, variant.authorities());
		pathItem.operation(method, operation);
	}

	/** Variants selected by headers or a body field: a oneOf body, allowed header values, authorities per variant. */
	private void describeVariantsOnOperation(OpenAPI openApi, OperationDefinition od, Operation operation,
			List<ChenilePolymorphVariant> variants, Set<String> pathVariables) {
		Schema<Object> oneOf = new Schema<>();
		Map<String, String> mapping = new LinkedHashMap<>();
		Set<String> discriminatorFields = new LinkedHashSet<>();
		Map<String, Set<String>> allowedValues = new LinkedHashMap<>();
		Map<String, List<String>> authorities = new LinkedHashMap<>();
		for (ChenilePolymorphVariant variant : variants) {
			Schema<?> body = bodySchema(openApi, od, variant);
			if (body != null) oneOf.addOneOfItem(body);
			ChenilePolymorphVariant.BodyDiscriminator discriminator = variant.bodyDiscriminator();
			if (discriminator != null && body != null && body.get$ref() != null) {
				discriminatorFields.add(discriminator.field());
				mapping.put(discriminator.value(), body.get$ref());
			}
			variant.fixedParameterValues().forEach((name, value) ->
					allowedValues.computeIfAbsent(name, k -> new LinkedHashSet<>()).add(String.valueOf(value)));
			if (!variant.authorities().isEmpty()) authorities.put(variant.name(), variant.authorities());
		}
		if (oneOf.getOneOf() != null && !oneOf.getOneOf().isEmpty()) {
			if (discriminatorFields.size() == 1) {
				oneOf.discriminator(new Discriminator()
						.propertyName(discriminatorFields.iterator().next()).mapping(mapping));
			}
			operation.requestBody(jsonBody(oneOf));
		}
		allowedValues.forEach((name, values) -> documentAllowedValues(operation, name, values, pathVariables));
		if (!authorities.isEmpty()) operation.addExtension(AUTHORITIES, authorities);
	}

	private void documentAllowedValues(Operation operation, String name, Set<String> values,
			Set<String> pathVariables) {
		Parameter parameter = operation.getParameters() == null ? null : operation.getParameters().stream()
				.filter(p -> name.equals(p.getName())).findFirst().orElse(null);
		if (parameter == null) {
			parameter = new Parameter().name(name).in(pathVariables.contains(name) ? "path" : "header")
					.required(pathVariables.contains(name));
			operation.addParametersItem(parameter);
		}
		Schema<Object> schema = new Schema<>();
		schema.type("string");
		values.forEach(schema::addEnumItemObject);
		parameter.schema(schema);
	}

	/**
	 * The schema of the operation's body for a variant (or the operation itself when variant is null): the variant's
	 * explicit JSON schema, else its type for the body parameter, else the operation's input type. Shared types
	 * become components of the document.
	 */
	private Schema<?> bodySchema(OpenAPI openApi, OperationDefinition od, ChenilePolymorphVariant variant) {
		ParamDefinition body = od.getParams() == null ? null : od.getParams().stream()
				.filter(param -> param.getType() == HttpBindingType.BODY).findFirst().orElse(null);
		if (body == null) return null;
		ObjectNode components = objectMapper.createObjectNode();
		ObjectNode schema;
		String explicitSchema = variant == null ? null : variant.parameterSchemas().get(body.getName());
		if (explicitSchema != null && !explicitSchema.isBlank()) {
			schema = schemaGenerator.withComponents((ObjectNode) objectMapper.readTree(explicitSchema), components);
		} else {
			Type type = variant == null ? null : variant.parameterTypes().get(body.getName());
			if (type == null) type = od.getInput() != null && od.getInput() != String.class ? od.getInput() : body.getParamType();
			schema = schemaGenerator.generateReference(type == null ? Object.class : type, components);
		}
		components.properties().forEach(entry ->
				openApi.getComponents().addSchemas(entry.getKey(), parse((ObjectNode) entry.getValue())));
		return parse(schema);
	}

	private Schema<?> parse(ObjectNode schema) {
		try {
			return Json31.mapper().readValue(schema.toString(), Schema.class);
		} catch (Exception e) {
			throw new IllegalStateException("Cannot convert JSON schema to OpenAPI: " + schema, e);
		}
	}

	private Set<String> pathVariables(String url) {
		Set<String> names = new LinkedHashSet<>();
		Matcher matcher = PATH_VARIABLE.matcher(url);
		while (matcher.find()) names.add(matcher.group(1));
		return names;
	}

	private Parameter pathParameter(String name) {
		return new Parameter().name(name).in("path").required(true).schema(new Schema<>().type("string"));
	}

	private RequestBody jsonBody(Schema<?> schema) {
		return new RequestBody().required(true)
				.content(new Content().addMediaType(APPLICATION_JSON, new MediaType().schema(schema)));
	}

	private ApiResponses defaultResponses() {
		return new ApiResponses().addApiResponse("200", new ApiResponse().description("OK"));
	}
}
