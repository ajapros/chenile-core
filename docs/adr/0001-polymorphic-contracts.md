# ADR 0001: polymorphic contracts, defined once and published everywhere

Status: Proposed (2026-11-28, revised 2026-11-29: authorities, names, descriptions, and security/OpenAPI edge cases)
Repositories: chenile-core (chenile-core, chenile-http, chenile-mcp), chenile-service-registry,
chenile-query-workflow-blueprints (workflow-service, workflow-mcp, query-mcp), chenile-security, chenile-proxies, cheniledocs.github.io

## Context

An operation is **polymorphic** when the type of its payload depends on the request: the workflow operation
`processById(id, eventId, payload)` takes a different payload for each event, a query takes a different search
request for each query name, and a body with a `"type"` field can be any subclass of a base class. Most frameworks
handle this badly. The Java signature says `Object` or a base class, so the generated contract (OpenAPI, MCP tool
schema) says nothing useful, and the real types live in configuration or in the developer's head.

The payload type is not the only thing that varies. **Who may call** the operation varies too: submitting an order
and cancelling it are both `processById`, but they need different authorities, and each query has its own ACLs. So
does **what the operation is called and how it is described**: an agent or an API reader needs `order_submit`,
"Submit the order for approval", not `processById`. Whatever varies per variant has to be decided per variant, and
decided the same way by every consumer.

Chenile already handles the runtime side. The contract side is spread over three places that each rediscover the
variants for themselves.

| Concern | Where it lives today | What it knows |
| --- | --- | --- |
| Typing the payload at runtime | `TransformationClassSelector` and the transformers (`chenile.transformers`, `JsonTransformer` by default) in the chenile-highway, with body type selectors (`@BodyTypeSelector`, JSON `bodyTypeSelectorComponentNames`): `StmBodyTypeSelector` (workflow events), `SubclassBodyTypeSelector` (`"type"` discriminator via `SubclassRegistry`) | the concrete type of this request |
| The MCP contract | `@ChenilePolymorph("bean")`, `ChenilePolymorphProvider`, `ChenilePolymorphVariant`, all in `chenile-mcp` (`org.chenile.mcp.model`); providers `ProcessIdPolymorph` (workflow-mcp) and `QueryPolymorph` (query-mcp) | one tool per variant, with the variant's parameter types or JSON schemas and fixed values |
| The OpenAPI contract | springdoc, plus one bespoke customizer, `ChenileOpenApiConfiguration` in workflow-service, which adds one path per workflow event | event-specific paths for workflow services only |
| The registry contract | `ChenileRemoteServiceDefinition` / `ChenileRemoteOperationDefinition` in chenile-service-registry | URL, HTTP method, parameter **Java class names**, output class name, and the *bean names* of body type selectors. No schemas and no variants |
| Required authorities | `@SecurityConfig(authorities = …)` or `@SecurityConfig(authoritiesSupplier = "bean")` read by `SecurityInterceptor` (chenile-security). Polymorphic suppliers: `StmAuthoritiesBuilder` (workflow-service) reads the `acls` metadata of the event named in the `eventID` header, or derives `<serviceReferenceId>_<eventId>`; the `queryAuthorities` lambda (`QueryConfiguration`) reads `QueryMetadata.getAcls()` for the `queryName` header | the authorities needed for *this* request, computed on the fly |
| Name and description | `@ChenileMCP(name, description)` and `ChenilePolymorphVariant.nameSuffix` / `description`, combined by `ChenileMCPInitializer.computeToolName` / `computeToolDescription` (variant description › `@ChenileMCP` › `OperationDefinition.description` › generated text) | the MCP tool name and description only |

Facts that shape the decision:

- **The same knowledge is read three times.** `ProcessIdPolymorph` and `ChenileOpenApiConfiguration` both read
  `StmBodyTypeSelector.getConfigs()` to list workflow events and their payload types; the selector itself uses the
  same map to type the request. A new kind of polymorphism (say a subclass hierarchy) today needs a selector, an
  MCP provider and an OpenAPI customizer written separately, and they can drift.
- **Authorities rediscover the variant too.** `StmAuthoritiesBuilder` resolves the same workflow event from the
  `eventID` header and reads the same STM event metadata that `StmBodyTypeSelector` and `ProcessIdPolymorph` read.
  The `queryAuthorities` lambda and `QueryPolymorph` both read `QueryMetadata` for the same query name. So a
  workflow event has its type, its tool and its ACLs worked out in three places, and a query in two. None of the
  published contracts says which authorities a variant needs: the MCP tool list offers tools the caller cannot
  invoke, OpenAPI is silent, and the registry cannot tell a gateway or a UI what a caller is allowed to do.
- **Names and descriptions are an MCP-only concern today.** The precedence rules for a variant's name and
  description live in `ChenileMCPInitializer`. OpenAPI operation ids and summaries come from springdoc's own rules,
  and the registry carries no description at all, so the same variant is named and described differently by each
  consumer.
- **`@ChenilePolymorph` is transport-neutral in meaning but not in packaging.** It describes the operation, not MCP,
  yet it lives in `chenile-mcp`, so a service that wants a polymorphic OpenAPI contract must depend on Spring AI.
  `ChenilePolymorphVariant` also uses Jackson 3's `TypeReference` while `ChenileToolCallback` uses Jackson 2's.
- **Since 2.1.36, MCP calls are typed in the highway.** A variant's parameter types now only shape the schema the
  agent sees; the body type selector does the real typing. So the variant list and the selector must agree, which
  is easiest if one is derived from the other.
- **A selector that sets no type leaves the body a string.** `TransformationClassSelector` uses a registered
  selector instead of the default type, and does not fall back when the selector sets nothing (found while moving
  MCP onto the entry point).
- **Contracts are scattered across mini monoliths.** Each deployable serves its own springdoc document. There is no
  place that shows the whole API of a Chenile system, even though every deployable already publishes its services
  to the registry at startup (`RemoteServiceRegistryInitializer`), and the registry is a separate, always-on
  deployable.
- **Not verified yet:** whether springdoc describes annotation (`@ChenileController`) and JSON-defined services
  correctly. Their routes are registered programmatically against `HttpEntryPoint`, so springdoc may see the generic
  handler instead of the service's signature.

## Decision

### 1. Payload typing stays a separate step in the chenile-highway

Choosing the payload type is its own interceptor (`TransformationClassSelector`), separate from deserialization
(the transformers, JSON by default) and invocation. This is the foundation of Chenile's polymorphism: the type is
decided per request from data (a header, a path variable, a `"type"` field, workflow metadata), and every transport
(HTTP, events, MCP, local proxies) gets it because every transport goes through the highway.

Two changes make the step complete:

- **Fallback.** If a registered selector leaves the body type unset, `TransformationClassSelector` falls back to
  the default type from the operation's input and `BODY` parameter metadata, and logs at debug level. A selector
  only has to handle the cases it cares about. To ease migration for existing services that rely on bodies remaining
  raw strings, this behavior is gated by `chenile.transform.selector-fallback` (default `true`; set it to `false` to
  keep the old behaviour). The switch is permanent: a deployable that wants raw strings when a selector declines can
  keep it off.
- **Selectors describe their variants with the same interface as providers.** A body type selector that knows its
  variants also implements `ChenilePolymorphProvider` (section 2). One bean then both types each request and lists
  every type it can produce, so the runtime and the contract cannot disagree. `StmBodyTypeSelector` (one variant per
  workflow event) and `SubclassBodyTypeSelector` (one variant per subclass registered in `SubclassRegistry`,
  discovered at startup by reading all its registrations; no classpath scanning) implement it. Registrations must be complete
  before the variant initializer runs, so lazy registrations are not published. A selector that does not implement it still works at runtime; its operation simply has no published
  variants.

### 2. `@ChenilePolymorph` moves to chenile-core and becomes the operation's contract

- `@ChenilePolymorph`, `ChenilePolymorphProvider` and `ChenilePolymorphVariant` move from `chenile-mcp` to
  chenile-core as `org.chenile.core.polymorph`, and are removed from `chenile-mcp`. `chenile-mcp` has no consumers
  yet, so there are no deprecated aliases: everything, including `workflow-mcp` and `query-mcp`, uses the new
  package.
- **One interface for every source of variants.** `ChenilePolymorphProvider.getVariants(service, operation)` is
  implemented both by explicit providers (such as `QueryPolymorph`, whose variants are per-query JSON schemas) and by
  body type selectors (section 1). No separate interface is introduced.
- **What a variant says.** A `ChenilePolymorphVariant` carries a name, a description, the parameter types or JSON
  schemas, parameter descriptions and fixed parameter values. `nameSuffix` is renamed to **`name`**: the variant's
  name is its complete, canonical name, not a suffix that consumers append to something else. Providers build it with
  a default helper on `ChenilePolymorphProvider` that follows the convention
  `<serviceName>_<operationName>_<suffix>` (for example `order_processById_submit`), and may return any other name
  they prefer (for example `order_submit`). Together with the operation's
  parameter definitions this is the whole contract:
  - the variant's payload type is the type given for the `BODY` parameter;
  - what selects the variant is a fixed parameter value, for example `eventId = "submit"`;
  - where that value travels comes from the parameter's `HttpBindingType`: a path variable or a header.

  One case has no parameter to carry the selecting value: subclass polymorphism, where a field inside the body
  chooses the type (`"type": "car"`). The record gains one optional component, `bodyDiscriminator` (field name and
  value), for that case only.
- The variant model uses `java.lang.reflect.Type` (and optional JSON schema text) instead of either Jackson's
  `TypeReference`. A single JSON Schema generator utility in `chenile-core` emits **JSON Schema Draft 2020-12**
  (matching OpenAPI 3.1). `chenile-mcp`, the OpenAPI customizer (section 4) and `chenile-service-registry` all use it
  for variant and body schemas, so a type is described the same way in every contract. (springdoc's own
  ModelConverters would otherwise describe the same type differently in a deployable's `/v3/api-docs`.) This adds a
  JSON Schema library dependency to chenile-core; MCP gets one through Spring AI today.
- **Variants are computed once, at startup,** by a chenile-core initializer, and stored on the
  `OperationDefinition` (`getVariants()`). MCP, OpenAPI and the registry all read that list; none of them calls a
  provider itself.
- **Where variants come from,** in order: the provider named by `@ChenilePolymorph("bean")`, if present; otherwise
  the operation's body type selector, if it implements `ChenilePolymorphProvider`. So most workflow and subclass
  operations become polymorphic contracts with no annotation and no extra code, and `ProcessIdPolymorph` is deleted.
- **Queries keep an explicit provider.** A query's request is always `SearchRequest<Map<String, Object>>`; the
  filters are not converted to a per-query type, so queries have no body type selector and need none. Only the
  contract varies per query (filter, sort and pagination schema, ACLs, description), and `QueryPolymorph` remains
  the explicit `@ChenilePolymorph` provider that describes it.
- JSON service definitions get the same option: `"polymorph": "beanName"` on an operation.

### 3. A variant also says who may call it and what it is called

Authorities, names and descriptions are decided per variant, in chenile-core, from the same variant list, and every
consumer reads the result instead of working it out again.

- **Authorities on the variant.** `ChenilePolymorphVariant` gains an optional `authorities` component (a list of
  authority names). Empty means "use the operation's authorities". `StmBodyTypeSelector` fills it from each event's
  `acls` metadata. When an event has no `acls` and the default ACL is enabled (`isDefaultAclRequired`, as today), the
  variant gets `<defaultBeanName>_<eventId>` (lower-cased), where the default bean name is the service's configured
  implementation bean. That is exactly the string `StmAuthoritiesBuilder` produces today when no selector or
  trajectory is involved, so existing role grants keep working, and it is known at startup. `QueryPolymorph` fills it from `QueryMetadata.getAcls()`. The provider that knows the variants is the
  only thing that knows their ACLs.
- **Deterministic variant resolution and body-discriminator safety.** Besides `bodyType`, `TransformationClassSelector`
  records which variant this request is, `exchange.getPolymorphVariant()`, by matching the variant's fixed parameter
  values against the bound headers and path variables (and `bodyDiscriminator` against the body):
  - **Specificity precedence:** When multiple variants match (such as multi-parameter polymorphism or a fallback
    variant alongside constrained variants), the variant with the highest number of matched fixed parameters and
    discriminator constraints wins. A **fallback variant** is one with no constraints; it matches any request that no
    constrained variant matches. Two variants with the same set of constraints fail the application at startup, and
    a tie at runtime (possible only with `resolveVariant`) is an error, never "first one wins".
  - **Lightweight body peeking:** reading `bodyDiscriminator` uses a streaming parser (Jackson `JsonParser`,
    stopping as soon as the discriminator field is read) instead of parsing the whole body, so the body is not
    parsed twice (once to find the variant, once by the transformers). This is an efficiency measure, not a security
    one: authentication happens in the Spring Security filter chain before the highway, and the transformers bind the
    full body before `SecurityInterceptor` (an operation-specific interceptor) authorizes it, exactly as for
    non-polymorphic operations today. Authorizing before binding would need the variant authority check to move
    ahead of the transformers; that is out of scope here (see open questions).
  - A provider whose variants depend on the request beyond static constraints—for example tenant-specific query
    definitions—overrides a default method, `ChenilePolymorphProvider.resolveVariant(exchange, operation)`.
- **One authorities supplier for every polymorphic operation.** chenile-security gets a generic supplier that
  returns the resolved variant's authorities, and the operation's `@SecurityConfig` authorities when the variant
  has none. For a workflow event that relies on the default ACL, the supplier computes `<serviceReferenceId>_<eventId>`
  from the bean actually selected (`constructServiceReference` has run by then). That equals the published value
  unless a trajectory or `ServiceSelector` picked a different bean, in which case the selected bean's string is
  enforced, as today. `SecurityInterceptor` is an operation-specific interceptor, which runs after the typing step, so the
  variant is always known by then. `StmAuthoritiesBuilder` and the `queryAuthorities` lambda are removed. (A
  deployable-wide pre-processor runs *before* typing and cannot see the variant; security that depends on the
  variant must not be a pre-processor.)
- **Names and descriptions resolved once.** The precedence that `ChenileMCPInitializer` applies today moves to the
  chenile-core variant initializer:
  - name of a variant: the variant's own `name` (section 2), used as is;
  - name of a non-polymorphic operation: explicit operation name, else `<serviceName>_<operationName>`;
  - description: variant description › explicit operation description › `OperationDefinition.description` ›
    generated text.

  The explicit name and description become transport-neutral attributes of the operation (`@ChenileOperation`
  and JSON `"description"` / `"contractName"`; service-level defaults on `@ChenileController`). `@ChenileMCP` is
  reduced to a marker that exposes the service or operation over MCP. The resolved name and description are stored
  on the `OperationDefinition` and on each variant.
- **Published the same way everywhere.** MCP uses the resolved name and description for tool names and
  descriptions, and knows each tool's authorities. Filtering `tools/list` by the caller is the goal (see open
  questions): when security is configured, a caller sees only the tools they hold the authorities for, and an
  anonymous caller sees only tools that need none; all tools are listed only when security is not configured. Calls
  are always authorized by `SecurityInterceptor`, so filtering is about usability, not enforcement. OpenAPI uses the same name as
  the operation id and the description as the summary, and documents the authorities per variant (an
  `x-chenile-authorities` extension, or scopes on the security requirement). The registry stores name, description
  and authorities per variant, so a gateway or a UI can tell what a caller may do without calling the service.

### 4. One OpenAPI customizer for all polymorphic operations

A single `OpenApiCustomizer` in chenile-http turns operation variants into OpenAPI, for every Chenile service
(controller, annotation and JSON definitions alike):

- **Fixed value on a path variable** (for example workflow events): one path per variant with that value filled
  in, as `ChenileOpenApiConfiguration` does today for workflows. Before registering an expanded path, the customizer
  checks for collisions (same HTTP method and path) against existing static routes (e.g., an explicit
  `GET /order/{id}/history` route colliding with a `GET` event path for an event named `history`) and fails fast on
  startup if a conflict exists.
- **Fixed value on a header:** one path, a `oneOf` request body, and the header documented with its allowed values.
- **`bodyDiscriminator`:** one path whose request body is a `oneOf` of the variant schemas with an OpenAPI
  `discriminator` mapping.

workflow-service's `ChenileOpenApiConfiguration` is replaced by this customizer once `StmBodyTypeSelector` implements
`ChenilePolymorphProvider`. If the springdoc check in Context shows that annotation and JSON services are
mis-described, the same customizer also writes their basic operations from the service definitions.

### 5. The service registry holds the whole contract and can publish it

At startup each deployable already publishes its service definitions. That payload grows to carry the contract in a
form the registry can use without the deployable's classes:

- `ChenileRemoteOperationDefinition` gains the request body schema, the response schema and the list of variants
  (name, description, discriminator, body schema), all as **JSON Schema Draft 2020-12**, generated by the publishing
  deployable from its own types. The registry stores and serves them as text; it never needs domain classes.
- Shared schemas are published once per service as named components and referenced from operations, to keep the
  payload small.
- The registry serves an **aggregated OpenAPI 3.1 document** for the whole system, built from every registered
  service, with each operation's server set from the service's `baseUrl`: `GET /serviceregistry/openapi`, plus one
  document per service, `GET /serviceregistry/{serviceId}/openapi`. They follow the registry's existing access rules; securing the
  registry (which would also cover these documents, with their schemas and `x-chenile-authorities`) is out of scope
  for this ADR.
- The registry document reflects the latest registered version of each service (and the union of startup variants
  for multi-tenant services); a deployable that is down still appears with the contract it last published.

### 6. Documentation: a dedicated section on polymorphism

The polymorphism story is told in one place on chenile.org, with three parts:

- **Concept:** why polymorphism is hard elsewhere and how Chenile does it: typing per request in the highway, one
  contract derived from the selector or a provider, published to MCP, OpenAPI and the registry. This extends
  concept 16 (polymorphism by configuration) or becomes its own concept page.
- **How it works:** an animated walkthrough of one polymorphic call: the discriminator is read, the selector picks
  the type, the transformer converts the body, and the same variants appear as MCP tools, OpenAPI `oneOf` and
  registry entries.
- **Developer guide:** writing a body type selector, implementing `ChenilePolymorphProvider` on it, when to write an
  explicit `@ChenilePolymorph` provider, and reading the aggregated contract from the registry.

## Consequences

- One source of truth per polymorphic operation. A new kind of polymorphism needs one selector (or one provider),
  and gets runtime typing, MCP tools, OpenAPI and registry contract together.
- Services can publish polymorphic OpenAPI without depending on Spring AI.
- One interface (`ChenilePolymorphProvider`) covers both selectors and explicit providers, so there is nothing new
  for developers to learn beyond implementing it on their selector.
- The registry becomes the place to read the API of a whole Chenile system, across mini monoliths.
- Authorities, names and descriptions are decided once per variant. A workflow event's type, tool, ACLs and
  documentation all come from its STM metadata through one provider; a query's from its `QueryMetadata`.
- Security for polymorphic operations no longer needs a hand-written supplier per kind of polymorphism.
  `StmAuthoritiesBuilder`, the `queryAuthorities` lambda and the naming logic in `ChenileMCPInitializer` are removed;
  `@ChenileMCP` loses its `name` and `description` attributes.
- The registry publication payload grows with schemas. Publication happens once per startup, so the cost is at
  startup, not per request; large services may need schema size limits or compression.
- The polymorph types leave `chenile-mcp` outright; `workflow-mcp` and `query-mcp` move to
  `org.chenile.core.polymorph` in the same release. `chenile-mcp` has no other consumers, so nothing else breaks.
  `ProcessIdPolymorph` and workflow-service's `ChenileOpenApiConfiguration` are removed.
- The fallback in section 1 is a behaviour change: a body that stayed a string because a selector set no type will
  now be converted to the default type unless `chenile.transform.selector-fallback=false` is set.

## Alternatives considered

- **Keep `@ChenilePolymorph` in chenile-mcp and add a separate OpenAPI mechanism.** Rejected: it keeps three copies
  of the same knowledge and ties a contract annotation to one transport.
- **Describe polymorphism with springdoc's own annotations (`@Schema(oneOf = …)`) on the DTOs.** Rejected as the
  main mechanism: it is static, so it cannot express variants that come from configuration, such as the events in a
  workflow's states XML or the queries discovered at startup.
- **Aggregate OpenAPI at the gateway by fetching each deployable's `/v3/api-docs`.** Rejected: every deployable must
  be up and reachable at aggregation time, and it duplicates what the registry already receives at startup.
- **A separate interface for selectors (`PolymorphicBodyTypes`, with its own variant and discriminator records).**
  Rejected: `ChenilePolymorphVariant` plus the operation's parameter definitions already say what a selector would
  say; a second interface would duplicate the model. Only the body-field case needed something new, and one optional
  record component covers it.
- **Keep authorities suppliers per kind of polymorphism (`StmAuthoritiesBuilder`, the query lambda).** Rejected:
  each one re-resolves the variant from a header, nothing publishes the result, and a new kind of polymorphism
  needs yet another supplier. The variant already identifies the request; its authorities belong on it.
- **Keep names and descriptions on `@ChenileMCP`.** Rejected: OpenAPI and the registry need the same names, and
  a transport annotation should not own the operation's identity.
- **Store Java type names in the registry and resolve them on read.** Rejected: the registry does not have the
  deployables' classes; JSON Schema is portable.

## Phased plan

1. **chenile-core:** fallback in `TransformationClassSelector` (gated by `chenile.transform.selector-fallback`); move
   `@ChenilePolymorph`, `ChenilePolymorphProvider` and `ChenilePolymorphVariant` to `org.chenile.core.polymorph`
   (with `Type` instead of `TypeReference`, `nameSuffix` renamed to `name` with the default naming helper, and the
   optional `bodyDiscriminator`) and delete them from chenile-mcp;
   shared JSON Schema Draft 2020-12 generator utility; variant initializer that uses the named provider or the
   selector and stores variants on `OperationDefinition`; `ChenileMCPInitializer` reads
   `OperationDefinition.getVariants()`; a spike on per-session `tools/list` filtering in Spring AI. Variant
   `authorities`; variant resolution in the typing step (`exchange.getPolymorphVariant()`, specificity precedence,
   startup ambiguity check, streaming `bodyDiscriminator` peek, `resolveVariant`); name and description resolution moved from
   `ChenileMCPInitializer` to chenile-core, with the attributes on `@ChenileOperation` / `@ChenileController` and
   JSON definitions. Cucumber features for the fallback, for variant computation from a selector and from a
   provider, for variant resolution, and for name and description precedence.
2. **chenile-core (chenile-http):** the generic OpenAPI customizer (with path collision detection); the springdoc
   check for annotation and JSON services, fixed if needed. (Note: `ChenileOpenApiConfiguration` in `workflow-service`
   remains active until Phase 4 completes to avoid any regression window.)
3. **chenile-security:** the generic variant authorities supplier, with `@SecurityConfig` authorities as the
   fallback and the selected bean's `<serviceReferenceId>_<eventId>` for workflow events on the default ACL. Cucumber features for a polymorphic
   operation whose variants need different authorities.
4. **chenile-query-workflow-blueprints:** `StmBodyTypeSelector` implements `ChenilePolymorphProvider` and fills
   variant authorities from the event `acls` (defaulting to `<defaultBeanName>_<eventId>` when `isDefaultAclRequired`); remove `ProcessIdPolymorph`,
   `ChenileOpenApiConfiguration`, `StmAuthoritiesBuilder` and the `queryAuthorities` lambda; `QueryPolymorph` moves to
   `org.chenile.core.polymorph` and fills authorities from `QueryMetadata`.
5. **chenile-service-registry:** JSON Schema Draft 2020-12 request, response and variant fields (with name,
   description and authorities); publication from `RemoteServiceRegistryInitializer`; aggregated and per-service
   OpenAPI 3.1 endpoints. chenile-proxies is
   unaffected but its registry model tests are updated.
6. **Documentation:** the concept, How it works and developer guide pages in section 6; release notes for the
   package move and the fallback.
7. **JGen:** generated services that use workflow or query blueprints pick up the new packages (JGen release
   after the Chenile release).

## Resolved design decisions (formerly Open Questions)

1. **Selector fallback toggle:** Added `chenile.transform.selector-fallback` (default `true`) so existing services
   expecting raw `String` bodies when a selector declines to type can opt out. The switch
   is kept permanently.
2. **Variant naming:** `nameSuffix` becomes `name`, the variant's complete name, defaulting to
   `<serviceName>_<operationName>_<suffix>`; MCP, OpenAPI and the registry use it unchanged, so one variant has one
   name everywhere.
3. **JSON Schema version & generation:** Standardized on **JSON Schema Draft 2020-12** (matching OpenAPI 3.1) via a
   shared schema generator utility in `chenile-core` used by `chenile-mcp`, the OpenAPI customizer and
   `chenile-service-registry`.
4. **Registry read authentication:** out of scope for now. The OpenAPI endpoints follow the registry's existing
   access rules; securing the registry is a separate decision.
5. **`SubclassRegistry` discovery:** `SubclassBodyTypeSelector` publishes one variant per subclass registered in
   `SubclassRegistry`, discovered at startup by reading all its registrations (no classpath scanning).
6. **Workflow default ACL:** Published contracts use `<defaultBeanName>_<eventId>` (the configured implementation
   bean, the same string as today) when explicit `acls` metadata is absent and the default ACL is enabled. The
   runtime supplier enforces `<serviceReferenceId>_<eventId>` for the bean actually selected, which differs only
   when a trajectory or `ServiceSelector` picks another bean. The service id is not used, because it usually differs
   from the bean name and would break existing role grants.
7. **Tenant-specific variants:** Startup publication emits the union of variants across tenants, while
   `resolveVariant(exchange, operation)` resolves tenant-specific definitions per request at runtime. (Per-tenant
   OpenAPI filtering via `?tenant=` query parameter may be added later if needed.)

## Open questions

1. **MCP `tools/list` filtering:** Spring AI registers tool callbacks once at startup. Does 2.0.0-M2 support a
   per-session tool list (and `tools/list_changed`), or does filtering need our own MCP handler? A spike decides
   this before section 3's filtering is committed.
2. **Authorize before binding:** should the variant authority check move ahead of the transformers, so an
   unauthorized caller's body is never fully bound? That changes the chain order for every operation, not just
   polymorphic ones.
