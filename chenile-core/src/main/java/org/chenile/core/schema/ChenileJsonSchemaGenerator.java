package org.chenile.core.schema;

import com.github.victools.jsonschema.generator.Option;
import com.github.victools.jsonschema.generator.OptionPreset;
import com.github.victools.jsonschema.generator.SchemaGenerator;
import com.github.victools.jsonschema.generator.SchemaGeneratorConfigBuilder;
import com.github.victools.jsonschema.generator.SchemaVersion;
import com.github.victools.jsonschema.module.jackson.JacksonModule;
import com.github.victools.jsonschema.module.jackson.JacksonOption;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.lang.reflect.Type;

/**
 * Generates the JSON Schema (Draft 2020-12, the dialect of OpenAPI 3.1) of a Java type. It is the one schema
 * generator for Chenile's published contracts, so MCP tools, OpenAPI and the service registry describe a type the
 * same way.
 * <p>The schema follows Jackson's view of the type (property names, {@code @JsonProperty(required = true)}) and
 * carries no <code>$schema</code> keyword, because it is usually embedded in a larger document. Referenced types are
 * placed under <code>$defs</code>, keyed by their simple class names.</p>
 * <p>For documents with shared schemas (OpenAPI, the service registry), {@link #generateReference} and
 * {@link #withComponents} move definitions into a components map and point references at
 * <code>#/components/schemas/</code>, so every contract names and shares types the same way.</p>
 */
public class ChenileJsonSchemaGenerator {
	/** Where shared schemas live in an OpenAPI-style document. */
	public static final String COMPONENTS_REF = "#/components/schemas/";
	private static final String DEFS_REF = "#/$defs/";

	private final SchemaGenerator generator;

	public ChenileJsonSchemaGenerator() {
		SchemaGeneratorConfigBuilder builder = new SchemaGeneratorConfigBuilder(SchemaVersion.DRAFT_2020_12,
				OptionPreset.PLAIN_JSON)
				.with(new JacksonModule(JacksonOption.RESPECT_JSONPROPERTY_REQUIRED))
				.with(Option.EXTRA_OPEN_API_FORMAT_VALUES, Option.PLAIN_DEFINITION_KEYS)
				.without(Option.SCHEMA_VERSION_INDICATOR);
		this.generator = new SchemaGenerator(builder.build());
	}

	/** The JSON Schema of a type, which may be generic (for example {@code List<Order>}). */
	public ObjectNode generate(Type type) {
		return generator.generateSchema(type);
	}

	/**
	 * The schema of a type for a document with shared components. Referenced types go into components; a named
	 * object type goes there too, under its simple class name, and a <code>$ref</code> to it is returned.
	 * Other types (scalars, collections, generics) are returned inline.
	 * @param components the document's components (name to schema); added to
	 */
	public ObjectNode generateReference(Type type, ObjectNode components) {
		ObjectNode schema = withComponents(generate(type), components);
		JsonNode schemaType = schema.get("type");
		boolean isObject = schemaType != null && schemaType.isValueNode() && "object".equals(schemaType.asString());
		if (!(type instanceof Class<?> clazz) || !isObject) return schema;
		components.set(clazz.getSimpleName(), schema);
		ObjectNode reference = schema.objectNode();
		reference.put("$ref", COMPONENTS_REF + clazz.getSimpleName());
		return reference;
	}

	/**
	 * Moves a schema's <code>$defs</code> into components and points its references (and theirs) at
	 * <code>#/components/schemas/</code>. Changes and returns the given schema.
	 */
	public ObjectNode withComponents(ObjectNode schema, ObjectNode components) {
		if (schema.remove("$defs") instanceof ObjectNode definitions) {
			definitions.properties().forEach(entry ->
					components.set(entry.getKey(), rewriteReferences((ObjectNode) entry.getValue())));
		}
		return rewriteReferences(schema);
	}

	private ObjectNode rewriteReferences(ObjectNode node) {
		JsonNode ref = node.get("$ref");
		if (ref != null && ref.isValueNode() && ref.asString().startsWith(DEFS_REF)) {
			node.put("$ref", COMPONENTS_REF + ref.asString().substring(DEFS_REF.length()));
		}
		node.properties().forEach(entry -> rewriteChildReferences(entry.getValue()));
		return node;
	}

	private void rewriteChildReferences(JsonNode node) {
		if (node instanceof ObjectNode objectNode) {
			rewriteReferences(objectNode);
			return;
		}
		if (node.isArray()) node.forEach(this::rewriteChildReferences);
	}
}
