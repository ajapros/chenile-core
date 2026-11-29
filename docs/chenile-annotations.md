# Chenile Annotations

Chenile supports an annotation-based registration path that produces the same internal runtime model as the service-definition JSON path.

This document explains:

- which annotations matter
- how annotated controllers are turned into `ChenileServiceDefinition` and `OperationDefinition`
- how that matches the JSON registration path
- when annotations are more convenient than JSON

## The core idea

The JSON path and the annotation path are two ways of producing the same internal metadata objects:

- `ChenileServiceDefinition`
- `OperationDefinition`

Once those objects are created and registered, the interceptor chain and invocation pipeline do not care where they came from.

That is the key equivalence to understand.

## The annotation registration path

Chenile service declaration is owned by `chenile-core`; HTTP exposure is an optional
second step supplied by `chenile-http`.

At application startup, the core initializer:

1. scans the Spring context for beans annotated with `@ChenileController`
2. creates a `ChenileServiceDefinition` for each controller
3. registers non-REST controller methods annotated with `@ChenileOperation`
4. resolves service bean, mock bean, and health checker bean references
5. registers the service into `ChenileConfiguration`

For controllers also annotated with Spring `@RestController`,
`chenile-http/src/main/java/org/chenile/http/init/HttpAnnotationChenileServiceInitializer.java`
continues to discover Spring mapping annotations and create HTTP operations.

This is the annotation equivalent of `ChenileServiceInitializer` loading a service JSON file.

## Main annotations

### `@ChenileController`

Defined in the `chenile-core` artifact at
`chenile-core/src/main/java/org/chenile/http/annotation/ChenileController.java`.
Its Java package is retained so existing imports remain source compatible.

Example:

```java
@RestController
@ChenileController(
		value = "jsonController",
		serviceName = "jsonService",
		serviceSelector = "customerServiceSelector")
public class JsonController extends ControllerSupport {
}
```

Important fields:

- `value`
- `serviceName`
- `serviceSelector`
- `healthCheckerName`
- `mockName`
- `interfaceClass`
- `registerInServiceRegistry`

What they mean:

- `value` is the Chenile service id
- `serviceName` is the Spring bean name of the actual service implementation
- `serviceSelector` optionally names a Spring bean implementing
  `ServiceSelector`. It can return a different implementation bean name for
  each exchange; returning `null` uses `serviceName`. Mock and trajectory
  overrides keep precedence over the selector.
- `healthCheckerName` and `mockName` match the equivalent JSON fields
- `registerInServiceRegistry` controls publication to the remote Chenile Service
  Registry and defaults to `true`; it never disables local Chenile registration

Equivalent JSON:

```json
{
  "id": "jsonController",
  "name": "jsonService"
}
```

One practical note: in annotation-based setups the controller bean and the service bean are different things. The controller is used to derive metadata and receive HTTP traffic, while the service bean is the actual target invoked by `ServiceInvoker`.

### Headless Chenile controllers

`@ChenileController` does not require Spring `@RestController`. A controller without
that Spring annotation is a normal Chenile service with no servlet requirement and no
HTTP endpoint. If `serviceName` is omitted, the controller bean itself is invoked.

```java
@ChenileController(value = "orderEvents", registerInServiceRegistry = false)
public class OrderEventsController {
    @ChenileOperation
    @SubscribeTo("order-created")
    public void consume(@ChenileBody OrderCreated event) {
        // Runs through the normal Chenile exchange and interceptor pipeline.
    }
}
```

`@ChenileOperation` is defined in `org.chenile.core.annotation`. Its first parameter
is not implicitly treated as a body. Mark the body parameter explicitly with
`@ChenileBody`; all unmarked parameters are resolved from exchange headers. A
headless controller can therefore be used by events, schedulers, file watchers, or a
serverless adapter without depending on `chenile-http`.

`@ChenileOperation` also carries the operation's transport-neutral contract:
`contractName` (its name in MCP, OpenAPI and the registry; default
`<serviceId>_<operationName>`) and `description` (default: the service's
`@ChenileController(description = ...)`, else generated text). It may be placed on an
HTTP controller method for these two attributes only; there it creates no operation.
`@ChenilePolymorph("beanName")` (`org.chenile.core.polymorph`) names the provider of
a polymorphic operation's variants; see `docs/adr/0001-polymorphic-contracts.md`.

The shared `OperationDefinitionProducerBase` in `chenile-core` resolves the
transport-neutral method metadata: `@ChenileBody`, subscriptions, body-type
selectors, interceptors, and Chenile extensions. HTTP's `SpringMvcMappingProducer`
inherits it and adds only Spring MVC request-body, URL, HTTP method, and response
wrapper behavior.

### Spring mapping annotations

The annotation path uses ordinary Spring MVC annotations:

- `@GetMapping`
- `@PostMapping`
- `@PutMapping`
- `@PatchMapping`
- `@DeleteMapping`

These are converted into Chenile operation metadata by the mapping producers in `chenile-http/src/main/java/org/chenile/http/init/od`.

For example:

```java
@PostMapping("/c/save")
public ResponseEntity<GenericResponse<JsonData>> save(
        HttpServletRequest request, @RequestBody JsonData jsonData) {
    return process("save", request, jsonData);
}
```

becomes an `OperationDefinition` roughly equivalent to:

```json
{
  "name": "save",
  "url": "/c/save",
  "httpMethod": "POST",
  "input": "org.chenile.http.test.service.JsonData",
  "params": [
    {
      "name": "jsonData",
      "type": "BODY"
    }
  ]
}
```

### `@InterceptedBy`

Defined in `chenile-http/src/main/java/org/chenile/http/annotation/InterceptedBy.java`.

Example:

```java
@PostMapping("/c/ping")
@InterceptedBy({"jsonInterceptor", "jsonInterceptor1"})
public ResponseEntity<GenericResponse<JsonData>> ping(
        HttpServletRequest request, @RequestBody JsonData jsonData) {
    return process("ping", request, jsonData);
}
```

Equivalent JSON:

```json
"interceptorComponentNames": ["jsonInterceptor", "jsonInterceptor1"]
```

At registration time, `OperationDefinitionProducerBase` resolves those bean names to interceptor commands and stores them on the `OperationDefinition`.

That means `operationSpecificProcessorsInterpolation` sees the same data whether it came from JSON or annotations.

### `@EventsSubscribedTo`

Defined in `chenile-http/src/main/java/org/chenile/http/annotation/EventsSubscribedTo.java`.

Example:

```java
@PostMapping("/c/save")
@EventsSubscribedTo({"event1", "event2"})
public ResponseEntity<GenericResponse<JsonData>> save(
        HttpServletRequest request, @RequestBody JsonData jsonData) {
    return process("save", request, jsonData);
}
```

Equivalent JSON:

```json
"eventSubscribedTo": ["event1", "event2"]
```

This ends up on the same `OperationDefinition.eventSubscribedTo` field used by the event subsystem.

For the full runtime event-registration and dispatch story, see `docs/events.md`.

### `@BodyTypeSelector`

Defined in `chenile-http/src/main/java/org/chenile/http/annotation/BodyTypeSelector.java`.

Example from the tests:

```java
@PostMapping("/add-capacity")
@BodyTypeSelector("subclassBodyTypeSelector")
public ResponseEntity<GenericResponse<Capacity>> addCapacity(
        HttpServletRequest request,
        @ChenileParamType(Vehicle.class) @RequestBody String vehicle) {
    return process(request, vehicle);
}
```

Equivalent JSON:

```json
"bodyTypeSelectorComponentNames": ["subclassBodyTypeSelector"]
```

This is the annotation equivalent of saying: the request body type is not fixed up front and must be selected dynamically.

### `@ChenileParamType`

Defined in `chenile-http/src/main/java/org/chenile/http/annotation/ChenileParamType.java`.

This annotation is used when the controller method signature is more specific or more transport-oriented than the actual service signature.

Example:

```java
@ChenileParamType(Vehicle.class) @RequestBody String vehicle
```

This tells Chenile:

- the controller receives a `String`
- but the underlying service contract should be treated as `Vehicle`

There is no exact one-field JSON equivalent because JSON already describes the service contract directly through `input` and `paramType` (with `paramClass` retained only as a raw-class compatibility field). External consumers should read `ParamDefinition.getParamType()`, not `getParamClass()`. `@ChenileParamType` exists mainly to bridge the gap between controller signatures and service signatures.

### `@ChenileResponseCodes`

Defined in `chenile-http/src/main/java/org/chenile/http/annotation/ChenileResponseCodes.java`.

Example:

```java
@ChenileResponseCodes(success = 201, warning = 200)
```

This populates the same `OperationDefinition.successHttpStatus` and `warningHttpStatus` fields that a JSON-based registration path would need to set in metadata.

### `@ChenileAnnotation`

Defined in `chenile-core/src/main/java/org/chenile/core/annotation/ChenileAnnotation.java`.

This is a meta-annotation. Any annotation marked with `@ChenileAnnotation` is automatically stored as extension metadata on the service or operation definition.

That lets Chenile or downstream modules attach policy metadata without changing the core model.

`@ChenileResponseCodes` is one example.

## How controller methods become `OperationDefinition`

The conversion happens in `chenile-http/src/main/java/org/chenile/http/init/od/SpringMvcMappingProducer.java`.

For each mapped controller method, it derives:

- operation name from the Java method name
- URL from the Spring mapping annotation
- HTTP method from the producer subclass
- consumes and produces from the Spring annotation
- output type from the method return type
- parameter bindings from the method arguments
- Chenile-specific metadata from annotations such as `@InterceptedBy`, `@EventsSubscribedTo`, and `@BodyTypeSelector`

The parameter binding rules are especially important:

- first parameter must be `HttpServletRequest`
- parameters with `@RequestBody` become Chenile `BODY` params
- other controller parameters default to Chenile `HEADER` params

That is how a controller method signature becomes the same kind of param metadata that JSON would have described explicitly.

## Side-by-side example

### JSON version

From `chenile-http/src/test/resources/org/chenile/http/test/service/service.json`:

```json
{
  "name": "jsonService",
  "id": "jsonService",
  "operations": [
    {
      "name": "save",
      "url": "/system/property",
      "httpMethod": "POST",
      "produces": "JSON",
      "consumes": "JSON",
      "input": "org.chenile.http.test.service.JsonData",
      "interceptorComponentNames": ["jsonInterceptor"],
      "params": [
        {
          "name": "jsonData",
          "type": "BODY"
        }
      ]
    }
  ]
}
```

### Annotation version

From `chenile-http/src/test/java/org/chenile/http/test/controller/JsonController.java`:

```java
@RestController
@ChenileController(value = "jsonController", serviceName = "jsonService")
public class JsonController extends ControllerSupport {

    @PostMapping("/c/save")
    @InterceptedBy("jsonInterceptor")
    @EventsSubscribedTo({"event1", "event2"})
    public ResponseEntity<GenericResponse<JsonData>> save(
            HttpServletRequest request, @RequestBody JsonData jsonData) {
        return process("save", request, jsonData);
    }
}
```

### Same result internally

These two paths differ in how metadata is expressed, but they converge on the same internal ideas:

- logical service metadata
- operation URL and HTTP method
- typed body input
- interceptor list
- event subscriptions
- parameter binding contract

After registration, both produce `OperationDefinition` and `ChenileServiceDefinition` objects that drive:

- URL mapping
- interceptor interpolation
- body transformation
- service invocation
- event subscription wiring

## Another side-by-side example: body type selection

### JSON version

```json
{
  "name": "s6",
  "bodyTypeSelectorComponentNames": ["s6BodyTypeSelector"],
  "params": [
    {
      "name": "param",
      "type": "BODY",
      "paramType": "java.lang.Object",
      "paramClass": "java.lang.Object"
    }
  ]
}
```

### Annotation version

From `CapacityController`:

```java
@PostMapping("/add-capacity")
@BodyTypeSelector("subclassBodyTypeSelector")
public ResponseEntity<GenericResponse<Capacity>> addCapacity(
        HttpServletRequest request,
        @ChenileParamType(Vehicle.class) @RequestBody String vehicle) {
    return process(request, vehicle);
}
```

Both tell Chenile that:

- the body type is dynamic
- a selector bean determines the effective type before transformation
- invocation should use the service contract type rather than the raw controller transport type

## Why annotations can achieve the same result

They achieve the same result because the annotation path does not bypass Chenile internals. It only changes how metadata is authored.

The annotation path still ends up filling the same fields on the same model objects:

- service id
- service bean name
- URL
- HTTP method
- input type
- output type
- parameter list
- interceptor list
- event subscriptions
- response codes

That is why the interceptor chain works identically for both paths.

## When to prefer annotations vs JSON

Annotations are usually better when:

- the team prefers code-local configuration
- controller and service evolution happen together
- Spring MVC annotations already define most of the needed metadata

JSON is usually better when:

- you want service metadata externalized
- you want to define services without dedicated controllers
- you want to reason about service contracts as configuration artifacts

In both cases, the runtime model is the same.

## Multiple URLs for an operation

A Spring MVC operation may declare aliases on the same method:

```java
@GetMapping({"/customers/{id}", "/customers/{id}/details"})
public ResponseEntity<GenericResponse<Customer>> getCustomer(
        HttpServletRequest request, @PathVariable String id) {
    return process(request, id);
}
```

Chenile keeps one operation definition, including its interceptors and event
subscriptions, and records all URL bindings. Spring MVC path variables come from
its actual matched route; JSON-configured handlers likewise use the winning URL
pattern rather than always extracting against the first URL.

Existing JSON definitions with a single `url` continue to work. To add aliases:

```json
{
  "name": "getCustomer",
  "httpMethod": "GET",
  "url": "/customers/{id}",
  "urls": ["/customers/{id}/details"]
}
```

`urls` may also be used on its own. `getUrls()` returns the ordered union of
`url` and `urls`, with duplicates removed. `getUrl()` retains the explicit `url`
when supplied, or returns the first `urls` entry. JSON property order does not
change that precedence. Existing Java `setUrl(...)` callers need no changes.
An operation with neither property has no HTTP binding and remains available
through its configured non-HTTP entry points.

Aliases share the operation's HTTP method and other metadata. This does not add
support for multiple HTTP methods or media types on one operation. Route collision
behavior between different operations is unchanged.

## Most relevant source files

- `chenile-core/src/main/java/org/chenile/http/annotation/ChenileController.java`
- `chenile-core/src/main/java/org/chenile/core/annotation/ChenileOperation.java`
- `chenile-core/src/main/java/org/chenile/core/init/AnnotationChenileServiceInitializer.java`
- `chenile-core/src/main/java/org/chenile/http/annotation/InterceptedBy.java`
- `chenile-core/src/main/java/org/chenile/http/annotation/EventsSubscribedTo.java`
- `chenile-core/src/main/java/org/chenile/http/annotation/BodyTypeSelector.java`
- `chenile-core/src/main/java/org/chenile/core/annotation/ChenileBody.java`
- `chenile-core/src/main/java/org/chenile/core/init/OperationDefinitionProducerBase.java`
- `chenile-http/src/main/java/org/chenile/http/annotation/ChenileParamType.java`
- `chenile-http/src/main/java/org/chenile/http/annotation/ChenileResponseCodes.java`
- `chenile-http/src/main/java/org/chenile/http/init/HttpAnnotationChenileServiceInitializer.java`
- `chenile-http/src/main/java/org/chenile/http/init/od/SpringMvcMappingProducer.java`
- `chenile-http/src/test/java/org/chenile/http/test/controller/JsonController.java`
- `chenile-http/src/test/java/org/chenile/http/test/controller/CapacityController.java`
- `chenile-http/src/test/resources/org/chenile/http/test/service/service.json`
